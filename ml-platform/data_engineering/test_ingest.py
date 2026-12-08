import os

import cv2
import numpy as np

from alpr_ml.geometry import yolo_pose_label
from data_engineering.validate_dataset_integrity import audit


def test_audit_flags_bad_corner_orders(tmp_path):
    labels = tmp_path / "labels" / "train"
    labels.mkdir(parents=True)
    quad = np.array([[50, 100], [350, 110], [345, 170], [48, 160]], float)
    (labels / "ok.txt").write_text(yolo_pose_label(quad, 400, 300) + "\n")
    (labels / "bowtie.txt").write_text(yolo_pose_label(quad[[0, 2, 1, 3]], 400, 300) + "\n")
    total, failures = audit(str(tmp_path / "labels"))
    assert total == 2 and len(failures) == 1 and "bowtie" in failures[0]


def _app_sample(root, sid, text, corners, skip=False):
    import json as _json
    d = root / "samples" / sid
    d.mkdir(parents=True)
    img = np.full((300, 400, 3), 90, np.uint8)
    cv2.fillPoly(img, [np.array(corners, np.int32)], (40, 200, 230))
    cv2.imwrite(str(d / "image.jpg"), img)
    (d / "label.json").write_text(_json.dumps({"schema": 1, "id": sid, "region": "DZ", "text": text, "skip": skip,
                                               "corners": corners, "image_width": 400, "image_height": 300}))


def test_ingest_app_samples(tmp_path):
    from data_engineering.ingest_app_samples import ingest as ingest_app
    quad = [[50, 100], [350, 110], [345, 170], [48, 160]]
    _app_sample(tmp_path, "1_DZ", "1234511816", quad)
    _app_sample(tmp_path, "2_DZ", "", quad, skip=True)
    _app_sample(tmp_path, "3_DZ", "99", quad)                       # fails DZ rules
    _app_sample(tmp_path, "4_DZ", "1234511816", [quad[0], quad[2], quad[1], quad[3]])  # bow-tie corners
    stats = ingest_app(str(tmp_path), str(tmp_path / "out"))
    assert stats["samples"] == 4 and stats["detector"] == 3 and stats["ocr"] == 1 and stats["skipped_text"] == 1
    assert len(stats["rejected"]) == 2
    total, failures = audit(str(tmp_path / "out" / "detector" / "labels"))
    assert total == 3 and failures == []


def test_label_studio_import_sorts_corners_and_reads_fields(tmp_path):
    import json as _json
    from data_engineering.label_studio import import_export
    common = {"id": "r1", "to_name": "image", "original_width": 1000, "original_height": 500}
    # Points clicked in an arbitrary order (BR, TL, BL, TR), in percent
    points = [[80, 60], [20, 40], [21, 61], [79, 41]]
    export = [{"data": {"image": "/data/local-files/?d=a.jpg", "file": "a.jpg"}, "annotations": [{
        "was_cancelled": False, "updated_at": "2026-10-23", "result": [
            {**common, "from_name": "plate", "type": "polygonlabels", "value": {"points": points, "polygonlabels": ["plate"]}},
            {**common, "from_name": "text", "type": "textarea", "value": {"text": ["12345 118-16"]}},
            {**common, "from_name": "layout", "type": "choices", "value": {"choices": ["1 line"]}},
            {**common, "from_name": "color", "type": "choices", "value": {"choices": ["yellow"]}},
        ]}]}]
    (tmp_path / "export.json").write_text(_json.dumps(export))
    stats = import_export(str(tmp_path / "export.json"), "review", str(tmp_path / "labels"))
    assert stats["plates"] == 1 and stats["problems"] == []
    label = _json.loads((tmp_path / "labels" / "a.json").read_text())["plates"][0]
    assert label["text"] == "1234511816"
    assert label["plate_color"] == "yellow" and label["layout_lines"] == 1
    np.testing.assert_allclose(label["corners"], [[200, 200], [790, 205], [800, 300], [210, 305]])
