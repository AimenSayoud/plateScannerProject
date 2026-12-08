#!/usr/bin/env python3
"""
build_detector_pack_dz.py
Builds the Algerian detector training pack (YOLO-pose, 1 class, 4 corners).

  LPA detection set  boxes from the dataset; corners refined from each box when the fit is
                     trustworthy (visibility 2), otherwise the box is kept and its corners are
                     marked unknown (visibility 0: no keypoint loss, the box still trains).
  Roboflow           algeria+france v1 (CC BY 4.0), only images whose plates are all confirmed
                     Algerian by data_engineering/classify_roboflow_af.py; corners as for LPA.
                     Split by plate number, as the same car appears in several images.
  synthetic          Algerian plates composited into scenes with exact corners (visibility 2).

The Kaggle Blida photos are deliberately excluded: they are the independent real test set.

  python data_engineering/build_detector_pack_dz.py --out datasets/detector_dz --synthetic 2000
"""

import argparse
import collections
import hashlib
import json
import os
import shutil
import sys
import zipfile

import cv2
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from alpr_ml.corner_refine import refine_box_to_corners  # noqa: E402
from alpr_ml.geometry import validate_quad, yolo_pose_label  # noqa: E402
from alpr_ml.synth.scenes import SceneGenerator  # noqa: E402

LPA_DETECTOR = "raw_data/lpa_sample/Detector"
ROBOFLOW = "raw_data/roboflow_algeria_france"
MAX_SIDE = 960


def split_of(key: str, val_percent: int = 10) -> str:
    return "val" if int(hashlib.sha1(key.encode()).hexdigest()[:8], 16) % 100 < val_percent else "train"


def write(out: str, split: str, stem: str, image_rgb: np.ndarray, lines) -> None:
    for sub in ("images", "labels"):
        os.makedirs(os.path.join(out, sub, split), exist_ok=True)
    cv2.imwrite(os.path.join(out, "images", split, stem + ".jpg"), cv2.cvtColor(image_rgb, cv2.COLOR_RGB2BGR),
                [cv2.IMWRITE_JPEG_QUALITY, 92])
    with open(os.path.join(out, "labels", split, stem + ".txt"), "w") as f:
        f.write("\n".join(lines) + "\n")


def add_real(out: str, split: str, key: str, image: np.ndarray, boxes, source: str, stats) -> None:
    """Writes one real image with its plate boxes, refining each box to corners when trustworthy."""
    h, w = image.shape[:2]
    scale = min(1.0, MAX_SIDE / max(h, w))
    lines = []
    for box in boxes:
        r = refine_box_to_corners(image, box)
        visibility = 0 if r.method == "box" else 2
        if not validate_quad(r.corners / [w, h])[0]:
            stats["invalid_quad"] += 1
            continue
        lines.append(yolo_pose_label(r.corners * scale, int(round(w * scale)), int(round(h * scale)), visibility=visibility))
        stats[f"{source}_corners_{'refined' if visibility else 'unknown'}"] += 1
    if not lines:
        stats[f"{source}_images_without_valid_box"] += 1
        return
    if scale < 1.0:
        image = cv2.resize(image, (int(round(w * scale)), int(round(h * scale))), interpolation=cv2.INTER_AREA)
    write(out, split, key, image, lines)
    stats[f"{source}_images_{split}"] += 1


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default="datasets/detector_dz")
    parser.add_argument("--synthetic", type=int, default=2000)
    parser.add_argument("--seed", type=int, default=0)
    args = parser.parse_args()
    if os.path.exists(args.out):
        shutil.rmtree(args.out)

    stats = collections.Counter()
    for folder in sorted(os.listdir(f"{LPA_DETECTOR}/images")):
        for name in sorted(os.listdir(f"{LPA_DETECTOR}/images/{folder}")):
            stem = os.path.splitext(name)[0]
            bgr = cv2.imread(f"{LPA_DETECTOR}/images/{folder}/{name}")
            if bgr is None:
                stats["unreadable"] += 1
                continue
            image = cv2.cvtColor(bgr, cv2.COLOR_BGR2RGB)
            h, w = image.shape[:2]
            boxes = []
            with open(f"{LPA_DETECTOR}/labels/{folder}/{stem}.txt") as f:
                for line in f.read().split("\n")[1:]:
                    p = line.split()
                    if len(p) == 4:
                        x1, y1, x2, y2 = map(float, p)
                        boxes.append((max(0, x1), max(0, y1), min(w, x2), min(h, y2)))
            key = f"lpa_{folder}_{stem}"
            add_real(args.out, split_of(key), key, image, boxes, "lpa", stats)

    with open(f"{ROBOFLOW}/classification.json") as f:
        classification = json.load(f)
    for rel, item in sorted(classification.items()):
        if item["kind"] != "algerian":
            continue
        image = cv2.cvtColor(cv2.imread(f"{ROBOFLOW}/extracted/{rel.split('/')[0]}/images/{rel.split('/')[1]}"), cv2.COLOR_BGR2RGB)
        key = "rf_" + hashlib.sha1(rel.encode()).hexdigest()[:12]
        split = split_of("+".join(sorted(p["ocr_dz_valid"] for p in item["plates"])))
        add_real(args.out, split, key, image, [p["box"] for p in item["plates"]], "roboflow", stats)

    gen = SceneGenerator(seed=args.seed)
    for i in range(args.synthetic):
        scene = gen.generate("DZ")
        split = "val" if i % 10 == 0 else "train"
        write(args.out, split, f"synth_{i:05d}", scene.image, [yolo_pose_label(scene.corners, gen.width, gen.height)])
        stats[f"synth_images_{split}"] += 1

    with open(os.path.join(args.out, "stats.json"), "w") as f:
        json.dump(dict(stats), f, indent=2)
    zip_path = args.out.rstrip("/") + ".zip"
    with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_STORED) as z:
        for root, _, files in os.walk(args.out):
            for fn in files:
                full = os.path.join(root, fn)
                z.write(full, os.path.relpath(full, os.path.dirname(args.out.rstrip("/"))))
    print(json.dumps(dict(stats), indent=2))
    print(f"pack: {zip_path} ({os.path.getsize(zip_path) / 1e6:.1f} MB)")


if __name__ == "__main__":
    main()
