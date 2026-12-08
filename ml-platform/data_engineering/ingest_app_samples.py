#!/usr/bin/env python3
"""
ingest_app_samples.py
Reads labelled samples exported from the app's photo mode (zip or folder with
samples/<id>/{image.jpg, crop.jpg, label.json}) and writes canonical training records:

  <out>/detector/images|labels/<split>/   YOLO-pose, corners as labelled (visibility 2)
  <out>/ocr/<split>/*.jpg + <split>.csv   crops re-cut from the labelled corners (not the
                                          on-device crop), text from the label

Skipped (unreadable) plates feed the detector only. Text that fails the DZ rules is reported,
not trained on. Splits use the plate number, so one car never lands in two splits.

  python data_engineering/ingest_app_samples.py exports/plate_samples_123.zip --out datasets/app_samples
"""

import argparse
import csv
import hashlib
import json
import os
import shutil
import sys
import tempfile
import zipfile

import cv2
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from alpr_ml.geometry import validate_quad, yolo_pose_label  # noqa: E402
from alpr_ml.preprocess import rectify  # noqa: E402
from alpr_ml.syntax import PlateSyntax  # noqa: E402

OCR_CROP_SIZE = (256, 64)


def split_of(key: str) -> str:
    h = int(hashlib.sha1(key.encode()).hexdigest()[:8], 16) % 10
    return "test" if h == 0 else "val" if h == 1 else "train"


def ingest(src: str, out: str) -> dict:
    tmp = None
    if zipfile.is_zipfile(src):
        tmp = tempfile.mkdtemp()
        with zipfile.ZipFile(src) as z:
            z.extractall(tmp)
        src = tmp
    samples_dir = os.path.join(src, "samples") if os.path.isdir(os.path.join(src, "samples")) else src
    syntax = PlateSyntax.load()
    stats = {"samples": 0, "detector": 0, "ocr": 0, "skipped_text": 0, "rejected": []}
    ocr_rows = {"train": [], "val": [], "test": []}
    try:
        for sid in sorted(os.listdir(samples_dir)):
            label_path = os.path.join(samples_dir, sid, "label.json")
            if not os.path.exists(label_path):
                continue
            stats["samples"] += 1
            with open(label_path) as f:
                label = json.load(f)
            image = cv2.cvtColor(cv2.imread(os.path.join(samples_dir, sid, "image.jpg")), cv2.COLOR_BGR2RGB)
            h, w = image.shape[:2]
            corners = np.array(label["corners"], dtype=np.float32)
            ok, reason = validate_quad(corners / [w, h])
            if not ok:
                stats["rejected"].append(f"{sid}: corners {reason}")
                continue
            text = label.get("text", "")
            key = text if text and not label.get("skip") else sid
            split = split_of(key)

            for sub in ("images", "labels"):
                os.makedirs(os.path.join(out, "detector", sub, split), exist_ok=True)
            stem = f"app_{sid}"
            cv2.imwrite(os.path.join(out, "detector", "images", split, stem + ".jpg"), cv2.cvtColor(image, cv2.COLOR_RGB2BGR))
            with open(os.path.join(out, "detector", "labels", split, stem + ".txt"), "w") as f:
                f.write(yolo_pose_label(corners, w, h) + "\n")
            stats["detector"] += 1

            if label.get("skip") or not text:
                stats["skipped_text"] += 1
                continue
            if syntax.validate_and_correct(text, label.get("region", "DZ")) != text:
                stats["rejected"].append(f"{sid}: text {text} fails {label.get('region', 'DZ')} rules")
                continue
            crop = rectify(image, corners, *OCR_CROP_SIZE)
            rel = f"{split}/{stem}.jpg"
            os.makedirs(os.path.join(out, "ocr", split), exist_ok=True)
            cv2.imwrite(os.path.join(out, "ocr", rel), cv2.cvtColor(crop, cv2.COLOR_RGB2BGR))
            ocr_rows[split].append((rel, text))
            stats["ocr"] += 1
    finally:
        if tmp:
            shutil.rmtree(tmp)

    for split, rows in ocr_rows.items():
        os.makedirs(os.path.join(out, "ocr"), exist_ok=True)
        with open(os.path.join(out, "ocr", f"{split}.csv"), "w", newline="") as f:
            wr = csv.writer(f)
            wr.writerow(["image_path", "plate_text"])
            wr.writerows(rows)
    return stats


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("src", help="exported zip or folder")
    parser.add_argument("--out", required=True)
    args = parser.parse_args()
    stats = ingest(args.src, args.out)
    print(json.dumps(stats, indent=2))


if __name__ == "__main__":
    main()
