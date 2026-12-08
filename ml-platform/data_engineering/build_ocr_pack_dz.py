#!/usr/bin/env python3
"""
build_ocr_pack_dz.py
Builds the Algerian OCR training pack (fast-plate-ocr CSV format: image_path,plate_text).

  real crops  LPA recognition set; text = file name (suffixes "_1", " (2)" mark duplicates).
              Re-split by plate number (hash), because LPA's own splits share plates.
              Labels failing the DZ syntax rules go to review.csv, never to training.
  roboflow    algeria+france v1 (CC BY 4.0) plate boxes confirmed Algerian by
              data_engineering/classify_roboflow_af.py. Their text is the Algerian OCR's own
              high-confidence reading (a pseudo-label), so they go to train only, oversampled less.
  synthetic   Algerian plates from alpr_ml.synth (+-3 px corner jitter, camera degradation).

Splits: train = real (oversampled) + roboflow + synthetic; val and test = LPA real only.

  python data_engineering/build_ocr_pack_dz.py --out datasets/ocr_dz --synthetic 20000
"""

import argparse
import csv
import hashlib
import json
import os
import re
import shutil
import sys
import zipfile

import cv2
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from alpr_ml.preprocess import rectify  # noqa: E402
from alpr_ml.synth.degrade import apply, plate_degradation  # noqa: E402
from alpr_ml.synth.plates import PlateRenderer  # noqa: E402
from alpr_ml.syntax import PlateSyntax  # noqa: E402

LPA_RECOGNITION = "raw_data/lpa_sample/recognition"
ROBOFLOW = "raw_data/roboflow_algeria_france"
SUFFIX = re.compile(r"(_\d+|\s*\(\d+\))$")


def plate_from_name(name: str) -> str:
    return SUFFIX.sub("", os.path.splitext(name)[0]).strip()


def split_of(plate: str) -> str:
    """80/10/10 by a hash of the plate number, so one plate never spans splits."""
    h = int(hashlib.sha1(plate.encode()).hexdigest()[:8], 16) % 10
    return "test" if h == 0 else "val" if h == 1 else "train"


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", default="datasets/ocr_dz")
    parser.add_argument("--synthetic", type=int, default=20000)
    parser.add_argument("--real-oversample", type=int, default=4)
    parser.add_argument("--roboflow-oversample", type=int, default=2)
    parser.add_argument("--seed", type=int, default=0)
    args = parser.parse_args()

    syntax = PlateSyntax.load()
    if os.path.exists(args.out):
        shutil.rmtree(args.out)
    rows = {"train": [], "val": [], "test": []}
    review, counts = [], {"train": 0, "val": 0, "test": 0}

    for src_split in sorted(os.listdir(LPA_RECOGNITION)):
        for name in sorted(os.listdir(os.path.join(LPA_RECOGNITION, src_split))):
            plate = plate_from_name(name)
            src = os.path.join(LPA_RECOGNITION, src_split, name)
            if syntax.validate_and_correct(plate, "DZ") != plate:
                review.append({"file": src, "label": plate})
                continue
            split = split_of(plate)
            rel = f"real/{split}/{counts[split]:05d}{os.path.splitext(name)[1].lower()}"
            os.makedirs(os.path.join(args.out, os.path.dirname(rel)), exist_ok=True)
            shutil.copyfile(src, os.path.join(args.out, rel))
            counts[split] += 1
            rows[split] += [(rel, plate)] * (args.real_oversample if split == "train" else 1)

    held_out = {p for s in ("val", "test") for _, p in rows[s]}
    with open(f"{ROBOFLOW}/classification.json") as f:
        classification = json.load(f)
    os.makedirs(os.path.join(args.out, "roboflow"), exist_ok=True)
    counts["roboflow"] = counts["roboflow_skipped_held_out"] = 0
    for rel_src, item in sorted(classification.items()):
        plates = [p for p in item["plates"] if p["kind"] == "algerian"]
        if not plates:
            continue
        image = cv2.imread(f"{ROBOFLOW}/extracted/{rel_src.split('/')[0]}/images/{rel_src.split('/')[1]}")
        for p in plates:
            if p["ocr_dz_valid"] in held_out:
                counts["roboflow_skipped_held_out"] += 1
                continue
            x1, y1, x2, y2 = p["box"]
            rel = f"roboflow/{counts['roboflow']:05d}.jpg"
            cv2.imwrite(os.path.join(args.out, rel), image[y1:y2, x1:x2], [cv2.IMWRITE_JPEG_QUALITY, 95])
            counts["roboflow"] += 1
            rows["train"] += [(rel, p["ocr_dz_valid"])] * args.roboflow_oversample

    renderer = PlateRenderer(syntax, seed=args.seed)
    degrade = plate_degradation()
    rng = np.random.default_rng(args.seed)
    os.makedirs(os.path.join(args.out, "synth"), exist_ok=True)
    for i in range(args.synthetic):
        plate = renderer.render("DZ")
        corners = plate.corners + rng.uniform(-3, 3, (4, 2)).astype(np.float32)
        crop = apply(degrade, rectify(plate.image, corners, 256, 64))
        rel = f"synth/{i:06d}.jpg"
        cv2.imwrite(os.path.join(args.out, rel), cv2.cvtColor(crop, cv2.COLOR_RGB2BGR), [cv2.IMWRITE_JPEG_QUALITY, 92])
        rows["train"].append((rel, plate.text))

    for split, items in rows.items():
        with open(os.path.join(args.out, f"{split}.csv"), "w", newline="") as f:
            w = csv.writer(f)
            w.writerow(["image_path", "plate_text"])
            w.writerows(items)
    with open(os.path.join(args.out, "review.csv"), "w", newline="") as f:
        w = csv.DictWriter(f, ["file", "label"])
        w.writeheader()
        w.writerows(review)

    stats = {
        "images": counts,
        "real_distinct_plates": {s: len({p for _, p in rows[s] if True}) for s in ("val", "test")},
        "train_rows": len(rows["train"]),
        "synthetic": args.synthetic,
        "real_oversample": args.real_oversample,
        "review_labels": len(review),
        "lengths_real": {s: dict(sorted({str(len(p)): sum(1 for _, q in set(rows[s]) if len(q) == len(p)) for _, p in set(rows[s])}.items())) for s in ("val", "test")},
    }
    with open(os.path.join(args.out, "stats.json"), "w") as f:
        json.dump(stats, f, indent=2)

    zip_path = args.out.rstrip("/") + ".zip"
    with zipfile.ZipFile(zip_path, "w", zipfile.ZIP_STORED) as z:
        for root, _, files in os.walk(args.out):
            for fn in files:
                full = os.path.join(root, fn)
                z.write(full, os.path.relpath(full, os.path.dirname(args.out.rstrip("/"))))
    print(json.dumps(stats, indent=2))
    print(f"pack: {zip_path} ({os.path.getsize(zip_path) / 1e6:.1f} MB)")


if __name__ == "__main__":
    main()
