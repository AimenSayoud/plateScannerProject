#!/usr/bin/env python3
"""
eval_ocr.py
Measures OCR exact-match accuracy per region on synthetic plates that went through the same
path as on device: rendered plate -> corner jitter (+-3 px, detector residual) -> rectify to the
OCR input -> camera degradation -> OCR -> regional validator.

Synthetic accuracy is an upper-bound sanity check, not a field accuracy claim.

  python training/eval_ocr.py --model artifacts/models/plate_ocr.onnx [--per-region 200]
"""

import argparse
import json
import math
import os
import sys

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
from alpr_ml.pipeline import Recognizer  # noqa: E402
from alpr_ml.preprocess import rectify  # noqa: E402
from alpr_ml.synth.degrade import apply, plate_degradation  # noqa: E402
from alpr_ml.synth.plates import STYLES, PlateRenderer  # noqa: E402
from alpr_ml.syntax import PlateSyntax  # noqa: E402


def wilson_interval(successes: int, n: int, z: float = 1.96):
    """95% Wilson score interval for a proportion."""
    if n == 0:
        return 0.0, 0.0
    p = successes / n
    denom = 1 + z * z / n
    center = (p + z * z / (2 * n)) / denom
    half = z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / denom
    return max(0.0, center - half), min(1.0, center + half)


def evaluate(model_path: str, contract: dict, per_region: int, seed: int, regions, jitter_px: float = 3.0) -> dict:
    rec = Recognizer(model_path, contract)
    syntax = PlateSyntax.load()
    renderer = PlateRenderer(syntax, seed=seed)
    degrade = plate_degradation()
    rng = np.random.default_rng(seed)
    results = {}
    for region in regions:
        raw_ok = valid_ok = 0
        for _ in range(per_region):
            plate = renderer.render(region)
            corners = plate.corners + rng.uniform(-jitter_px, jitter_px, (4, 2)).astype(np.float32)
            crop = apply(degrade, rectify(plate.image, corners, contract["width"], contract["height"]))
            text = rec.recognize(crop).text
            raw_ok += text == plate.text
            valid_ok += syntax.validate_and_correct(text, region) == plate.text
        lo, hi = wilson_interval(valid_ok, per_region)
        results[region] = {
            "n": per_region,
            "raw_exact": raw_ok / per_region,
            "validated_exact": valid_ok / per_region,
            "validated_ci95": [round(lo, 4), round(hi, 4)],
        }
        print(f"{region}: raw {raw_ok}/{per_region}  validated {valid_ok}/{per_region}  CI95 [{lo:.2f}, {hi:.2f}]")
    return results


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", required=True)
    parser.add_argument("--contract", help="defaults to <model>_contract.json")
    parser.add_argument("--per-region", type=int, default=200)
    parser.add_argument("--seed", type=int, default=1234)
    parser.add_argument("--out", help="defaults to <model>_eval.json")
    parser.add_argument("--regions", default=",".join(STYLES), help="comma-separated region codes")
    args = parser.parse_args()

    stem = os.path.splitext(args.model)[0]
    with open(args.contract or stem + "_contract.json") as f:
        contract = json.load(f)
    report = {
        "dataset": "synthetic plates (alpr_ml.synth), +-3 px corner jitter, plate_degradation()",
        "seed": args.seed,
        "regions": evaluate(args.model, contract, args.per_region, args.seed, args.regions.split(",")),
    }
    with open(args.out or stem + "_eval.json", "w") as f:
        json.dump(report, f, indent=2)


if __name__ == "__main__":
    main()
