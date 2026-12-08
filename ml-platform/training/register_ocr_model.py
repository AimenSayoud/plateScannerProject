#!/usr/bin/env python3
"""
register_ocr_model.py
Brings a trained fast-plate-ocr ONNX model into artifacts/models:
  1. contract JSON derived from the plate config YAML and the ONNX graph (cross-checked);
  2. dynamic INT8 copy;
  3. exact-match accuracy of FP32 and INT8 on a real CSV split (image_path,plate_text);
  4. keeps INT8 only if it loses at most --max-int8-drop points, and writes <name>_eval.json.

  python training/register_ocr_model.py --onnx out/plate_ocr_dz_w192.onnx --plate-config out/plate_ocr_dz_w192_plate_config.yaml \
      --name plate_ocr_dz --eval-csv datasets/ocr_dz/test.csv
"""

import argparse
import csv
import json
import os
import shutil
import sys

import cv2
import numpy as np
import yaml

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
from alpr_ml.pipeline import Recognizer  # noqa: E402
from model_compiler.export_and_simplify_onnx import describe_contract  # noqa: E402
from model_compiler.quantize_mixed_precision import quantize_ocr_dynamic_int8  # noqa: E402

MODELS_DIR = os.path.join(os.path.dirname(HERE), "artifacts", "models")


def contract_from(onnx_path: str, plate_config: dict) -> dict:
    graph = describe_contract(onnx_path)
    inp = graph["inputs"][0]
    _, h, w, ch = inp["shape"]
    if (h, w) != (plate_config["img_height"], plate_config["img_width"]):
        raise ValueError(f"graph input {inp['shape']} disagrees with plate config")
    slots, alphabet = plate_config["max_plate_slots"], plate_config["alphabet"]
    plate_out = next((o for o in graph["outputs"] if o["shape"][1:] == [slots, len(alphabet)]), None)
    if plate_out is None:
        raise ValueError(f"no output of shape [N, {slots}, {len(alphabet)}] in {graph['outputs']}")
    if plate_config.get("keep_aspect_ratio"):
        raise ValueError("keep_aspect_ratio=True is not supported by the Kotlin recognizer")
    return {
        "input_name": inp["name"], "layout": "NHWC",
        "dtype": {"uint8": "UINT8", "float32": "FLOAT32"}[inp["dtype"]],
        "height": h, "width": w, "channels": ch,
        "color": plate_config.get("image_color_mode", "rgb"), "resize": "plain", "decoder": "FIXED_SLOT",
        "output_name": plate_out["name"], "max_slots": slots, "alphabet": alphabet,
        "pad_char": plate_config["pad_char"], "region_output_name": None, "regions": [],
    }


def exact_match(onnx_path: str, contract: dict, csv_path: str) -> dict:
    rec = Recognizer(onnx_path, contract)
    base = os.path.dirname(os.path.abspath(csv_path))
    ok = n = 0
    by_len = {}
    with open(csv_path) as f:
        for row in csv.DictReader(f):
            img = cv2.cvtColor(cv2.imread(os.path.join(base, row["image_path"])), cv2.COLOR_BGR2RGB)
            hit = rec.recognize(img).text == row["plate_text"]
            ok += hit
            n += 1
            k = str(len(row["plate_text"]))
            a, b = by_len.get(k, (0, 0))
            by_len[k] = (a + hit, b + 1)
    return {"exact": ok / n, "n": n, "by_length": {k: f"{a}/{b}" for k, (a, b) in sorted(by_len.items())}}


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--onnx", required=True)
    parser.add_argument("--plate-config", required=True)
    parser.add_argument("--name", required=True, help="base name in artifacts/models")
    parser.add_argument("--eval-csv", required=True)
    parser.add_argument("--max-int8-drop", type=float, default=0.5, help="percentage points")
    args = parser.parse_args()

    with open(args.plate_config) as f:
        plate_config = yaml.safe_load(f)
    fp32 = os.path.join(MODELS_DIR, f"{args.name}.onnx")
    int8 = os.path.join(MODELS_DIR, f"{args.name}_int8.onnx")
    shutil.copyfile(args.onnx, fp32)
    contract = contract_from(fp32, plate_config)
    quantize_ocr_dynamic_int8(fp32, int8)

    results = {"fp32": exact_match(fp32, contract, args.eval_csv), "int8": exact_match(int8, contract, args.eval_csv)}
    drop = 100 * (results["fp32"]["exact"] - results["int8"]["exact"])
    shipped = int8 if drop <= args.max_int8_drop else fp32
    for path in (fp32, int8):
        stem = os.path.splitext(path)[0]
        with open(stem + "_contract.json", "w") as f:
            json.dump(contract, f, indent=2)
        with open(stem + "_eval.json", "w") as f:
            json.dump({"dataset": f"real crops: {args.eval_csv}", "results": results,
                       "int8_drop_points": round(drop, 2), "shipped": os.path.basename(shipped)}, f, indent=2)
    print(json.dumps({"results": results, "int8_drop_points": round(drop, 2), "ship": os.path.basename(shipped)}, indent=2))


if __name__ == "__main__":
    main()
