#!/usr/bin/env python3
"""
verify_golden_parity.py
Runs the real models over shared-specs/golden-test-suite and enforces two separate gates:

  PARITY    the Python reference pipeline reproduces the stored expectations (determinism, and
            the suite is not stale: model checksums must match the manifest). The Kotlin side
            of parity is GoldenParityTest in :core-alpr-engine.
  ACCURACY  detector corner error and end-to-end exact match against ground truth, with a 95%
            Wilson interval, against the thresholds in golden-test-suite/gates.json.

Exit code 0 only if both gates pass. Nothing is simulated: missing models or images fail.
"""

import argparse
import json
import math
import os
import sys

import cv2
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
from alpr_ml import SPECS_DIR  # noqa: E402
from alpr_ml.pipeline import ReferencePipeline  # noqa: E402
from alpr_ml.preprocess import rectify  # noqa: E402

GOLDEN_DIR = os.path.join(SPECS_DIR, "golden-test-suite")
MODELS_DIR = os.path.abspath(os.path.join(HERE, "..", "artifacts", "models"))


class GateFailure(Exception):
    pass


def wilson(successes: int, n: int, z: float = 1.96):
    if n == 0:
        return 0.0, 0.0
    p = successes / n
    d = 1 + z * z / n
    c = (p + z * z / (2 * n)) / d
    h = z * math.sqrt(p * (1 - p) / n + z * z / (4 * n * n)) / d
    return c - h, c + h


def load(models_dir: str, golden_dir: str):
    manifest_path = os.path.join(models_dir, "manifest.json")
    expected_path = os.path.join(golden_dir, "expected.json")
    for p in (manifest_path, expected_path, os.path.join(golden_dir, "gates.json")):
        if not os.path.exists(p):
            raise GateFailure(f"missing {p}")
    with open(manifest_path) as f:
        manifest = json.load(f)
    with open(expected_path) as f:
        expected = json.load(f)
    with open(os.path.join(golden_dir, "gates.json")) as f:
        gates = json.load(f)
    for role, m in expected["models"].items():
        if manifest["models"][role]["sha256"] != m["sha256"]:
            raise GateFailure(f"golden suite is stale for {role}: regenerate with build_golden_suite.py")
    return expected, gates


def run(models_dir: str, golden_dir: str) -> dict:
    expected, gates = load(models_dir, golden_dir)
    pipeline = ReferencePipeline(models_dir)
    ocr_c = pipeline.recognizer.c

    max_prob_diff, max_corner_diff = 0.0, 0.0
    corner_errors, detected, exact = [], 0, 0
    for case in expected["cases"]:
        path = os.path.join(golden_dir, case["image"])
        if not os.path.exists(path):
            raise GateFailure(f"missing golden image {path}")
        image = cv2.cvtColor(cv2.imread(path), cv2.COLOR_BGR2RGB)
        gt = np.array(case["ground_truth"]["corners"], dtype=np.float64)

        # Parity: recompute the stored Python outputs
        det = pipeline.detector.detect(image, min_confidence=0.0)
        max_corner_diff = max(max_corner_diff, float(np.abs(det.corners - np.array(case["python"]["detector_corners"])).max()))
        probs = pipeline.recognizer.probabilities(rectify(image, gt, ocr_c["width"], ocr_c["height"]))
        max_prob_diff = max(max_prob_diff, float(np.abs(probs.flatten() - np.array(case["python"]["ocr_probs_on_gt_crop"])).max()))

        # Accuracy: end to end against ground truth
        result = pipeline.process(image, case["region"], min_confidence=gates["min_detector_confidence"])
        if result is not None:
            detected += 1
            corner_errors.append(float(np.linalg.norm(result.detection.corners - gt, axis=1).mean()))
            exact += result.validated == case["ground_truth"]["plate"]

    n = len(expected["cases"])
    lo, hi = wilson(exact, n)
    report = {
        "cases": n,
        "parity": {"max_corner_diff_px": max_corner_diff, "max_ocr_prob_diff": max_prob_diff},
        "accuracy": {
            "detection_rate": detected / n,
            "mean_corner_error_px": float(np.mean(corner_errors)) if corner_errors else None,
            "exact_match": exact / n,
            "exact_match_ci95": [round(lo, 4), round(hi, 4)],
        },
    }
    report["parity_pass"] = max_corner_diff <= gates["max_python_corner_drift_px"] and max_prob_diff <= gates["max_python_prob_drift"]
    err = report["accuracy"]["mean_corner_error_px"]
    report["accuracy_pass"] = (
        report["accuracy"]["detection_rate"] >= gates["min_detection_rate"]
        and err is not None and err <= gates["max_mean_corner_error_px"]
        and report["accuracy"]["exact_match"] >= gates["min_exact_match"]
    )
    return report


def main():
    parser = argparse.ArgumentParser(description="Golden parity and accuracy gates")
    parser.add_argument("--models-dir", default=MODELS_DIR)
    parser.add_argument("--golden-dir", default=GOLDEN_DIR)
    parser.add_argument("--gate", choices=["parity", "accuracy", "all"], default="all",
                        help="CI runs 'parity' on every push; releases require 'all'")
    args = parser.parse_args()
    try:
        report = run(args.models_dir, args.golden_dir)
    except GateFailure as e:
        print(f"[FAIL] {e}", file=sys.stderr)
        sys.exit(1)
    print(json.dumps(report, indent=2))
    print(f"PARITY: {'PASS' if report['parity_pass'] else 'FAIL'} | ACCURACY: {'PASS' if report['accuracy_pass'] else 'FAIL'}")
    passed = {"parity": report["parity_pass"], "accuracy": report["accuracy_pass"],
              "all": report["parity_pass"] and report["accuracy_pass"]}[args.gate]
    sys.exit(0 if passed else 1)


if __name__ == "__main__":
    main()
