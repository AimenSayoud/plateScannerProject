#!/usr/bin/env python3
"""
label_studio.py
Round trip between our models and Label Studio for correcting plate labels on the desktop.

  prelabel  run the current detector + OCR on a review folder and write Label Studio tasks with
            predictions (plate polygon, plate number) so labelling becomes correcting.
  import    convert a Label Studio JSON export into canonical labels: one JSON per image with
            plates[{corners (TL, TR, BR, BL, pixels), text, layout_lines, plate_color, unreadable}].

  python data_engineering/label_studio.py prelabel raw_data/kaggle_amineipad/review --models artifacts/models --out raw_data/kaggle_amineipad/ls_tasks.json
  python data_engineering/label_studio.py import export.json --images raw_data/kaggle_amineipad/review --out raw_data/kaggle_amineipad/labels

Label Studio must serve the review folder as local files (see tools/label_studio/README.md).
"""

import argparse
import json
import os
import sys
import uuid

import cv2
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from alpr_ml.geometry import sort_corners_clockwise, validate_quad  # noqa: E402

LABEL_CONFIG = """<View>
  <Header value="Fix the plate outline (4 corners on the plate's outer edge), then type the number"/>
  <Image name="image" value="$image" zoom="true" zoomControl="true" rotateControl="false"/>
  <PolygonLabels name="plate" toName="image" strokeWidth="2" pointSize="small" opacity="0.25">
    <Label value="plate" background="#00C853"/>
  </PolygonLabels>
  <TextArea name="text" toName="image" perRegion="true" editable="true" maxSubmissions="1"
            placeholder="digits only, as printed, e.g. 1234511816"/>
  <Choices name="layout" toName="image" perRegion="true" choice="single" showInLine="true">
    <Choice value="1 line"/><Choice value="2 lines"/><Choice value="3 lines"/>
  </Choices>
  <Choices name="color" toName="image" perRegion="true" choice="single" showInLine="true">
    <Choice value="yellow"/><Choice value="white"/>
  </Choices>
  <Choices name="quality" toName="image" perRegion="true" choice="single" showInLine="true">
    <Choice value="readable"/><Choice value="unreadable"/>
  </Choices>
</View>
"""


def prelabel(review_dir: str, models_dir: str, out: str, url_prefix: str) -> int:
    from alpr_ml.pipeline import ReferencePipeline
    from alpr_ml.preprocess import rectify

    pipe = ReferencePipeline(models_dir)
    c = pipe.recognizer.c
    with open(os.path.join(review_dir, "manifest.json")) as f:
        manifest = json.load(f)
    tasks = []
    for item in manifest:
        image = cv2.cvtColor(cv2.imread(os.path.join(review_dir, item["file"])), cv2.COLOR_BGR2RGB)
        h, w = image.shape[:2]
        task = {"data": {"image": f"{url_prefix}{item['file']}", "file": item["file"]}}
        det = pipe.detector.detect(image, min_confidence=0.25)
        if det is not None:
            text = pipe.recognizer.recognize(rectify(image, det.corners, c["width"], c["height"])).text
            rid = uuid.uuid4().hex[:10]
            points = [[float(x) / w * 100, float(y) / h * 100] for x, y in det.corners]
            common = {"id": rid, "to_name": "image", "original_width": w, "original_height": h}
            task["predictions"] = [{
                "model_version": "prelabel",
                "score": float(det.score),
                "result": [
                    {**common, "from_name": "plate", "type": "polygonlabels",
                     "value": {"points": points, "polygonlabels": ["plate"], "closed": True}},
                    {**common, "from_name": "text", "type": "textarea", "value": {"text": [text]}},
                ],
            }]
        tasks.append(task)
    with open(out, "w") as f:
        json.dump(tasks, f, indent=1)
    return len(tasks)


def _region_fields(results):
    """Groups Label Studio results by region id."""
    regions = {}
    for r in results:
        regions.setdefault(r["id"], {})[r["from_name"]] = r
    return regions


def import_export(export_path: str, images_dir: str, out_dir: str) -> dict:
    with open(export_path) as f:
        tasks = json.load(f)
    os.makedirs(out_dir, exist_ok=True)
    stats = {"images": 0, "plates": 0, "unreadable": 0, "problems": []}
    for task in tasks:
        name = task["data"].get("file") or os.path.basename(task["data"]["image"].split("d=")[-1])
        annotations = [a for a in task.get("annotations", []) if not a.get("was_cancelled")]
        if not annotations:
            continue
        ann = max(annotations, key=lambda a: a.get("updated_at") or a.get("created_at") or "")
        plates = []
        for rid, fields in _region_fields(ann["result"]).items():
            poly = fields.get("plate")
            if poly is None:
                continue
            w, h = poly["original_width"], poly["original_height"]
            pts = np.array(poly["value"]["points"], dtype=np.float64) / 100 * [w, h]
            if len(pts) != 4:
                stats["problems"].append(f"{name}: plate outline has {len(pts)} points, expected 4")
                continue
            corners = sort_corners_clockwise(pts)
            ok, reason = validate_quad(corners / [w, h])
            if not ok:
                stats["problems"].append(f"{name}: {reason}")
                continue
            text = "".join(fields.get("text", {}).get("value", {}).get("text", [""])).strip()
            text = "".join(ch for ch in text if ch.isdigit())
            quality = fields.get("quality", {}).get("value", {}).get("choices", ["readable"])[0]
            layout = fields.get("layout", {}).get("value", {}).get("choices", ["1 line"])[0]
            plates.append({
                "corners": np.round(corners, 2).tolist(),
                "text": "" if quality == "unreadable" else text,
                "unreadable": quality == "unreadable",
                "layout_lines": int(layout[0]),
                "plate_color": fields.get("color", {}).get("value", {}).get("choices", [None])[0],
            })
            stats["plates"] += 1
            stats["unreadable"] += quality == "unreadable"
            if quality != "unreadable" and not text:
                stats["problems"].append(f"{name}: readable plate without a number")
        with open(os.path.join(out_dir, os.path.splitext(name)[0] + ".json"), "w") as f:
            json.dump({"file": name, "images_dir": images_dir, "plates": plates}, f, indent=1)
        stats["images"] += 1
    return stats


def main():
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="cmd", required=True)
    p = sub.add_parser("prelabel")
    p.add_argument("review_dir")
    p.add_argument("--models", default="artifacts/models")
    p.add_argument("--out", required=True)
    p.add_argument("--url-prefix", default="/data/local-files/?d=")
    i = sub.add_parser("import")
    i.add_argument("export")
    i.add_argument("--images", required=True)
    i.add_argument("--out", required=True)
    c = sub.add_parser("config")
    c.add_argument("--out", required=True)
    args = parser.parse_args()

    if args.cmd == "prelabel":
        print(f"{prelabel(args.review_dir, args.models, args.out, args.url_prefix)} tasks -> {args.out}")
    elif args.cmd == "import":
        print(json.dumps(import_export(args.export, args.images, args.out), indent=2))
    else:
        with open(args.out, "w") as f:
            f.write(LABEL_CONFIG)
        print(f"label config -> {args.out}")


if __name__ == "__main__":
    main()
