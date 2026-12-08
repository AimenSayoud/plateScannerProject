#!/usr/bin/env python3
"""
prepare_review_images.py
Normalises a folder of photos for labelling and evaluation: applies EXIF orientation, resizes
to at most --max-side pixels, re-encodes without EXIF (drops any GPS data), and writes
manifest.json mapping each output to its source file and SHA-256.

  python data_engineering/prepare_review_images.py raw_data/kaggle_amineipad/extracted/Matricules raw_data/kaggle_amineipad/review
"""

import argparse
import hashlib
import json
import os

from PIL import Image, ImageOps


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("src")
    parser.add_argument("dst")
    parser.add_argument("--max-side", type=int, default=1600)
    args = parser.parse_args()
    os.makedirs(args.dst, exist_ok=True)
    manifest = []
    for name in sorted(os.listdir(args.src)):
        if not name.lower().endswith((".jpg", ".jpeg", ".png")):
            continue
        path = os.path.join(args.src, name)
        with open(path, "rb") as f:
            sha = hashlib.sha256(f.read()).hexdigest()
        im = ImageOps.exif_transpose(Image.open(path)).convert("RGB")
        im.thumbnail((args.max_side, args.max_side), Image.LANCZOS)
        out_name = os.path.splitext(name)[0] + ".jpg"
        im.save(os.path.join(args.dst, out_name), quality=92)  # no exif= argument: metadata dropped
        manifest.append({"file": out_name, "source": name, "source_sha256": sha, "width": im.width, "height": im.height})
    with open(os.path.join(args.dst, "manifest.json"), "w") as f:
        json.dump(manifest, f, indent=1)
    print(f"{len(manifest)} images -> {args.dst}")


if __name__ == "__main__":
    main()
