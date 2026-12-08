#!/usr/bin/env python3
"""
build_model_manifest.py
Writes artifacts/models/manifest.json: the single description of the shipped models that the
Android app, the parity gate and the reference pipeline all read.

Each entry records the file, its SHA-256 and size, the tensor contract (derived from the graph),
licence, provenance, a quality label and evaluation results. `--check` re-hashes the files and
fails if anything drifted (used by the release-readiness gate).

  python model_compiler/build_model_manifest.py --detector plate_detector.onnx --ocr plate_ocr_int8.onnx \
      --detector-quality smoke --ocr-quality candidate
  python model_compiler/build_model_manifest.py --check
"""

import argparse
import ast
import hashlib
import json
import os
import sys

import onnx

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
from model_compiler.export_and_simplify_onnx import describe_contract  # noqa: E402

MODELS_DIR = os.path.abspath(os.path.join(HERE, "..", "artifacts", "models"))
MANIFEST = os.path.join(MODELS_DIR, "manifest.json")
QUALITY = ("smoke", "candidate", "production")


def sha256(path: str) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def detector_contract(path: str) -> dict:
    graph = describe_contract(path)
    meta = {p.key: p.value for p in onnx.load(path, load_external_data=False).metadata_props}
    inp, out = graph["inputs"][0], graph["outputs"][0]
    _, channels, h, w = inp["shape"]
    kpt = ast.literal_eval(meta.get("kpt_shape", "[4, 3]"))
    if channels != 3 or h != w:
        raise ValueError(f"unexpected detector input {inp['shape']}")
    if out["shape"][2] != 6 + kpt[0] * kpt[1]:
        raise ValueError(f"output {out['shape']} does not match kpt_shape {kpt} with embedded NMS")
    return {
        "input_name": inp["name"],
        "input_size": h,
        "pad_value": 114,
        "max_detections": out["shape"][1],
        "num_keypoints": kpt[0],
        "output_name": out["name"],
    }


def entry(path: str, contract: dict, quality: str, license_: str, source: str, evaluation) -> dict:
    return {
        "file": os.path.basename(path),
        "sha256": sha256(path),
        "bytes": os.path.getsize(path),
        "quality": quality,
        "license": license_,
        "source": source,
        "contract": contract,
        "evaluation": evaluation,
    }


def _load_json(path: str):
    if path and os.path.exists(path):
        with open(path) as f:
            return json.load(f)
    return None


def build(args) -> dict:
    det_path = os.path.join(MODELS_DIR, args.detector)
    ocr_path = os.path.join(MODELS_DIR, args.ocr)
    det_meta = {p.key: p.value for p in onnx.load(det_path, load_external_data=False).metadata_props}
    summary = _load_json(args.detector_summary)
    det_eval = None
    if summary:
        det_eval = {k: summary[k] for k in ("pose_mAP50_95", "pose_mAP50", "box_mAP50_95") if k in summary}
        det_eval["dataset"] = args.detector_dataset
    corner_eval = _load_json(os.path.splitext(det_path)[0] + "_eval.json")
    if corner_eval:
        det_eval = {**(det_eval or {}), "corner_accuracy": corner_eval}
    ocr_contract = _load_json(os.path.splitext(ocr_path)[0] + "_contract.json")
    if ocr_contract is None:
        raise FileNotFoundError(f"missing OCR contract next to {ocr_path}")
    return {
        "schema_version": 1,
        "models": {
            "detector": entry(det_path, detector_contract(det_path), args.detector_quality,
                              det_meta.get("license", "unknown"),
                              f"Ultralytics {det_meta.get('version', '?')} YOLO pose, {det_meta.get('description', '')}",
                              det_eval),
            "ocr": entry(ocr_path, ocr_contract, args.ocr_quality, "MIT (fast-plate-ocr)",
                         args.ocr_source, _load_json(os.path.splitext(ocr_path)[0] + "_eval.json")),
        },
    }


def check() -> int:
    manifest = _load_json(MANIFEST)
    if manifest is None:
        print(f"[FAIL] no manifest at {MANIFEST}", file=sys.stderr)
        return 1
    status = 0
    for name, m in manifest["models"].items():
        path = os.path.join(MODELS_DIR, m["file"])
        if not os.path.exists(path):
            print(f"[FAIL] {name}: {m['file']} missing", file=sys.stderr)
            status = 1
        elif sha256(path) != m["sha256"]:
            print(f"[FAIL] {name}: {m['file']} checksum mismatch", file=sys.stderr)
            status = 1
        else:
            print(f"[OK] {name}: {m['file']} {m['bytes']} bytes, quality={m['quality']}")
    return status


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    parser.add_argument("--detector", default="plate_detector.onnx")
    parser.add_argument("--ocr", default="plate_ocr_int8.onnx")
    parser.add_argument("--detector-quality", choices=QUALITY, default="smoke")
    parser.add_argument("--ocr-quality", choices=QUALITY, default="candidate")
    parser.add_argument("--detector-summary", help="summary.json written by training/train_detector.py")
    parser.add_argument("--detector-dataset", default="synthetic scenes (alpr_ml.synth.scenes)")
    parser.add_argument("--ocr-source", default="fast-plate-ocr cct-xs-v2-global-model, dynamic INT8")
    args = parser.parse_args()

    if args.check:
        sys.exit(check())
    manifest = build(args)
    with open(MANIFEST, "w") as f:
        json.dump(manifest, f, indent=2)
    print(f"wrote {MANIFEST}")
    sys.exit(check())


if __name__ == "__main__":
    main()
