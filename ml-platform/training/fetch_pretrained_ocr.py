#!/usr/bin/env python3
"""
fetch_pretrained_ocr.py
Copies the pretrained fast-plate-ocr model (MIT) into artifacts/models and writes its tensor
contract, derived from the model's own plate config and ONNX graph (never typed by hand).

  python training/fetch_pretrained_ocr.py [--model cct-xs-v2-global-model]
"""

import argparse
import json
import os
import shutil
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
from model_compiler.export_and_simplify_onnx import describe_contract  # noqa: E402

MODELS_DIR = os.path.join(os.path.dirname(HERE), "artifacts", "models")


def ocr_contract(recognizer, onnx_path: str) -> dict:
    graph = describe_contract(onnx_path)
    inp = graph["inputs"][0]
    plate_out = next(o for o in graph["outputs"] if o["name"] == recognizer.plate_output_name)
    cfg = recognizer.config
    _, height, width, channels = inp["shape"]
    if (height, width) != (cfg.img_height, cfg.img_width):
        raise ValueError(f"graph input {inp['shape']} disagrees with plate config {cfg.img_height}x{cfg.img_width}")
    if plate_out["shape"][1:] != [cfg.max_plate_slots, len(cfg.alphabet)]:
        raise ValueError(f"plate output {plate_out['shape']} disagrees with config")
    if cfg.keep_aspect_ratio:
        raise ValueError("keep_aspect_ratio=True needs letterbox preprocessing, which the Kotlin recognizer does not do")
    return {
        "input_name": inp["name"],
        "layout": "NHWC",
        "dtype": {"uint8": "UINT8", "float32": "FLOAT32"}[inp["dtype"]],
        "height": height,
        "width": width,
        "channels": channels,
        "color": cfg.image_color_mode,
        "resize": "plain",
        "decoder": "FIXED_SLOT",
        "output_name": recognizer.plate_output_name,
        "max_slots": cfg.max_plate_slots,
        "alphabet": cfg.alphabet,
        "pad_char": cfg.pad_char,
        "region_output_name": recognizer.region_output_name if recognizer.has_region_head else None,
        "regions": list(cfg.plate_regions or []),
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", default="cct-xs-v2-global-model")
    parser.add_argument("--out", default=os.path.join(MODELS_DIR, "plate_ocr.onnx"))
    args = parser.parse_args()

    from fast_plate_ocr import LicensePlateRecognizer

    rec = LicensePlateRecognizer(args.model, providers=["CPUExecutionProvider"])
    src = rec.model._model_path if hasattr(rec.model, "_model_path") else None
    if not src:
        cache = os.path.join(os.path.expanduser("~"), ".cache", "fast-plate-ocr", args.model)
        src = next(os.path.join(cache, f) for f in os.listdir(cache) if f.endswith(".onnx"))
    os.makedirs(os.path.dirname(args.out), exist_ok=True)
    shutil.copyfile(src, args.out)

    contract = ocr_contract(rec, args.out)
    contract_path = os.path.splitext(args.out)[0] + "_contract.json"
    with open(contract_path, "w") as f:
        json.dump(contract, f, indent=2)
    print(f"{args.model} -> {args.out}\ncontract -> {contract_path}")
    print(json.dumps({k: v for k, v in contract.items() if k != "regions"}, indent=2))


if __name__ == "__main__":
    main()
