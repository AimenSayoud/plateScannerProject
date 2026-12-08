#!/usr/bin/env python3
"""
build_golden_suite.py
Regenerates shared-specs/golden-test-suite from the current models:
  images/*.png    synthetic scenes with known ground-truth corners and text (lossless)
  expected.json   ground truth + the Python reference pipeline's outputs for every image
                  (detector corners, OCR probabilities on the rectified crop, decoded text)

The Kotlin GoldenParityTest replays every case and must reproduce the Python outputs; the
accuracy gate compares the outputs against ground truth. Real licensed images can be added
under images/real/ with hand labels (plan decision D4); they are kept on regeneration.
"""

import argparse
import json
import os
import shutil
import sys

import cv2
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
from alpr_ml import SPECS_DIR  # noqa: E402
from alpr_ml.pipeline import ReferencePipeline  # noqa: E402
from alpr_ml.preprocess import rectify  # noqa: E402
from alpr_ml.synth.plates import STYLES  # noqa: E402
from alpr_ml.synth.scenes import SceneGenerator  # noqa: E402

GOLDEN_DIR = os.path.join(SPECS_DIR, "golden-test-suite")
MODELS_DIR = os.path.abspath(os.path.join(HERE, "..", "artifacts", "models"))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--per-region", type=int, default=3)
    parser.add_argument("--seed", type=int, default=2026)
    parser.add_argument("--regions", default="DZ", help="comma-separated; the shipped OCR is Algerian-only")
    args = parser.parse_args()

    with open(os.path.join(MODELS_DIR, "manifest.json")) as f:
        manifest = json.load(f)
    pipeline = ReferencePipeline(MODELS_DIR)
    ocr_c = pipeline.recognizer.c

    img_dir = os.path.join(GOLDEN_DIR, "images")
    if os.path.isdir(img_dir):
        for name in os.listdir(img_dir):
            if name.endswith(".png"):
                os.remove(os.path.join(img_dir, name))
    os.makedirs(img_dir, exist_ok=True)

    gen = SceneGenerator(seed=args.seed)
    cases = []
    for region in args.regions.split(","):
        if region not in STYLES:
            raise SystemExit(f"unknown region {region}")
        for i in range(args.per_region):
            scene = gen.generate(region)
            case_id = f"{region.lower()}_{i:02d}"
            cv2.imwrite(os.path.join(img_dir, case_id + ".png"), cv2.cvtColor(scene.image, cv2.COLOR_RGB2BGR))

            # Re-read exactly as the tests will, so expectations are computed on the stored bytes
            image = cv2.cvtColor(cv2.imread(os.path.join(img_dir, case_id + ".png")), cv2.COLOR_BGR2RGB)
            det = pipeline.detector.detect(image, min_confidence=0.0)
            # Expectations use exactly the stored (rounded) corners: the OCR is sensitive enough
            # that a 0.001 px corner change moves its probabilities by up to ~0.2.
            gt_corners = np.round(scene.corners.astype(np.float64), 3)
            # OCR parity is checked on the crop rectified from the *ground-truth* corners, so it
            # stays meaningful even when the (smoke) detector misses the plate.
            gt_crop = rectify(image, gt_corners, ocr_c["width"], ocr_c["height"])
            probs = pipeline.recognizer.probabilities(gt_crop)
            text = pipeline.recognizer.recognize(gt_crop).text
            cases.append({
                "id": case_id,
                "image": f"images/{case_id}.png",
                "region": region,
                "ground_truth": {"plate": scene.plate.text, "corners": gt_corners.tolist(),
                                 "two_line": scene.plate.two_line},
                "python": {
                    "detector_score": round(det.score, 6),
                    "detector_corners": np.round(det.corners, 4).tolist(),
                    "ocr_probs_on_gt_crop": np.round(probs, 6).flatten().tolist(),
                    "ocr_text_on_gt_crop": text,
                    "validated_on_gt_crop": pipeline.syntax.validate_and_correct(text, region),
                },
            })

    expected = {
        "suite_version": 2,
        "description": "Synthetic golden scenes; regenerate with ml-platform/model_compiler/build_golden_suite.py",
        "models": {k: {"file": v["file"], "sha256": v["sha256"]} for k, v in manifest["models"].items()},
        "cases": cases,
    }
    with open(os.path.join(GOLDEN_DIR, "expected.json"), "w") as f:
        json.dump(expected, f, indent=1)
    print(f"wrote {len(cases)} golden cases to {GOLDEN_DIR}")


if __name__ == "__main__":
    main()
