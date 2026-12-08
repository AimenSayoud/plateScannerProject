#!/usr/bin/env python3
"""
train_detector.py
Trains the Stage 1 plate corner detector with Ultralytics and exports it to ONNX with embedded NMS.

  python training/train_detector.py --data <dataset dir> [--profile smoke] [--device cpu]

<dataset dir> must contain images/{train,val} and labels/{train,val} (YOLO pose); see
training/make_synthetic_detector_dataset.py for the synthetic source.
"""

import argparse
import json
import os
import sys

import yaml

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
from alpr_ml.geometry import parse_yolo_pose_label, validate_quad  # noqa: E402
from model_compiler.export_and_simplify_onnx import describe_contract  # noqa: E402

DEFAULT_CONFIG = os.path.join(HERE, "configs", "detector.yaml")
RUNS_DIR = os.path.join(os.path.dirname(HERE), "artifacts", "runs")


def check_labels(data_dir: str) -> int:
    """Fails on the first label that is not a valid clockwise quad (plan v3 gate A)."""
    count = 0
    for split in ("train", "val"):
        label_dir = os.path.join(data_dir, "labels", split)
        if not os.path.isdir(label_dir):
            raise FileNotFoundError(f"missing {label_dir}")
        for name in os.listdir(label_dir):
            with open(os.path.join(label_dir, name)) as f:
                for line in f:
                    if line.strip():
                        ok, reason = validate_quad(parse_yolo_pose_label(line))
                        if not ok:
                            raise ValueError(f"{name}: {reason}")
                        count += 1
    return count


def write_data_yaml(data_dir: str, cfg: dict) -> str:
    data = {"path": os.path.abspath(data_dir), "train": "images/train", "val": "images/val", **cfg["dataset"]}
    path = os.path.join(data_dir, "data.yaml")
    with open(path, "w") as f:
        yaml.safe_dump(data, f, sort_keys=False)
    return path


def main():
    parser = argparse.ArgumentParser(description="Train and export the plate corner detector")
    parser.add_argument("--data", required=True, help="YOLO-pose dataset directory")
    parser.add_argument("--config", default=DEFAULT_CONFIG)
    parser.add_argument("--profile", choices=["smoke"], help="Override settings for a quick CPU run")
    parser.add_argument("--device", default=None, help="e.g. cpu, 0, mps")
    parser.add_argument("--epochs", type=int, help="Override the epoch count")
    parser.add_argument("--name", default="detector")
    parser.add_argument("--export-to", help="Copy the exported ONNX to this path")
    args = parser.parse_args()

    with open(args.config) as f:
        cfg = yaml.safe_load(f)
    train_args = dict(cfg["train"])
    if args.profile:
        train_args.update(cfg["profiles"][args.profile])
    if args.device is not None:
        train_args["device"] = args.device
    if args.epochs is not None:
        train_args["epochs"] = args.epochs

    n_labels = check_labels(args.data)
    print(f"--> {n_labels} labels verified clockwise and non-self-intersecting")
    data_yaml = write_data_yaml(args.data, cfg)

    # Never let Ultralytics pip-install packages behind our pinned requirements.
    os.environ["YOLO_AUTOINSTALL"] = "False"
    from ultralytics import YOLO

    model = YOLO(cfg["model"])
    model.train(data=data_yaml, project=RUNS_DIR, name=args.name, exist_ok=True, **train_args)
    metrics = model.val(data=data_yaml, imgsz=train_args["imgsz"], split="val")
    best = os.path.join(RUNS_DIR, args.name, "weights", "best.pt")

    exported = YOLO(best).export(format="onnx", nms=True, dynamic=False, simplify=True, **cfg["export"])
    summary = {
        "checkpoint": best,
        "onnx": exported,
        "pose_mAP50_95": float(metrics.pose.map),
        "pose_mAP50": float(metrics.pose.map50),
        "box_mAP50_95": float(metrics.box.map),
        "train_args": train_args,
        "labels": n_labels,
        "contract": describe_contract(exported),
    }
    if args.export_to:
        import shutil
        shutil.copyfile(exported, args.export_to)
        summary["onnx"] = args.export_to
    with open(os.path.join(RUNS_DIR, args.name, "summary.json"), "w") as f:
        json.dump(summary, f, indent=2)
    print(json.dumps({k: summary[k] for k in ("pose_mAP50_95", "pose_mAP50", "box_mAP50_95", "onnx")}, indent=2))


if __name__ == "__main__":
    main()
