#!/usr/bin/env python3
"""
Splits the Roboflow algeria+france set into Algerian / French / unsure per plate:
French plates always contain letters (and usually a blue euroband on the left);
Algerian plates are 10-11 digits. The global (37-character) OCR reads each boxed plate: two or
more letters make it French. The rest are confirmed by the Algerian OCR: a reading that passes the
DZ syntax rules with mean character confidence >= the first argument (default 0.9) is Algerian,
anything else unsure.
Writes classification.json next to the extracted export.
"""

import json
import os
import sys
from collections import Counter

import cv2
import numpy as np

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from alpr_ml.pipeline import Recognizer  # noqa: E402
from alpr_ml.syntax import PlateSyntax  # noqa: E402

ROOT = "raw_data/roboflow_algeria_france/extracted"
OCR = "artifacts/models/plate_ocr.onnx"
OCR_DZ = "artifacts/models/plate_ocr_dz_int8.onnx"


def blue_band(crop: np.ndarray) -> bool:
    left = crop[:, : max(2, crop.shape[1] // 9)]
    hsv = cv2.cvtColor(left, cv2.COLOR_RGB2HSV)
    blue = (hsv[..., 0] >= 95) & (hsv[..., 0] <= 130) & (hsv[..., 1] >= 90) & (hsv[..., 2] >= 50)
    return bool(blue.mean() > 0.35)


def main():
    min_confidence = float(sys.argv[1]) if len(sys.argv) > 1 else 0.9
    with open("artifacts/models/plate_ocr_contract.json") as f:
        rec = Recognizer(OCR, json.load(f))
    with open("artifacts/models/plate_ocr_dz_int8_contract.json") as f:
        rec_dz = Recognizer(OCR_DZ, json.load(f))
    syntax = PlateSyntax.load()
    out, counts = {}, Counter()
    for split in ("train", "valid", "test"):
        for name in sorted(os.listdir(f"{ROOT}/{split}/images")):
            img = cv2.cvtColor(cv2.imread(f"{ROOT}/{split}/images/{name}"), cv2.COLOR_BGR2RGB)
            h, w = img.shape[:2]
            label = f"{ROOT}/{split}/labels/{os.path.splitext(name)[0]}.txt"
            plates = []
            for line in open(label).read().split("\n") if os.path.exists(label) else []:
                p = line.split()
                if len(p) < 5:
                    continue
                cx, cy, bw, bh = (float(v) for v in p[1:5])
                x1, y1 = int(max(0, (cx - bw / 2) * w)), int(max(0, (cy - bh / 2) * h))
                x2, y2 = int(min(w, (cx + bw / 2) * w)), int(min(h, (cy + bh / 2) * h))
                if x2 - x1 < 8 or y2 - y1 < 4:
                    continue
                crop = img[y1:y2, x1:x2]
                text = rec.recognize(crop).text
                letters = sum(ch.isalpha() for ch in text)
                band = blue_band(crop)
                # Letters decide: French plates always have them, Algerian plates never do.
                # The blue band is recorded but not trusted (some Algerian plates have a blue strip).
                entry = {"box": [x1, y1, x2, y2], "ocr": text, "blue_band": band}
                if letters >= 2:
                    entry["kind"] = "french"
                else:
                    dz = rec_dz.recognize(crop)
                    valid = syntax.validate_and_correct(dz.text, "DZ")
                    entry.update(ocr_dz=dz.text, ocr_dz_confidence=round(dz.mean_confidence, 3), ocr_dz_valid=valid)
                    entry["kind"] = "algerian" if valid and dz.mean_confidence >= min_confidence else "unsure"
                plates.append(entry)
            kinds = {p["kind"] for p in plates}
            image_kind = "algerian" if kinds == {"algerian"} else "french" if kinds == {"french"} else "mixed_or_unsure" if plates else "no_plate"
            out[f"{split}/{name}"] = {"kind": image_kind, "plates": plates}
            counts[image_kind] += 1
    with open("raw_data/roboflow_algeria_france/classification.json", "w") as f:
        json.dump(out, f, indent=1)
    print(dict(counts))


if __name__ == "__main__":
    main()
