#!/usr/bin/env python3
"""
train_detector.py
Training orchestrator for Stage 1 YOLO11n-pose 4-corner keypoint detector.
Loads yolo11n_pose_plate.yaml, validates dataset and keypoint contracts,
and manages checkpointing and logging.
"""

import argparse
import os
import sys
import yaml

CONFIGS_DIR = os.path.join(os.path.dirname(__file__), "configs")
DEFAULT_CONFIG_PATH = os.path.join(CONFIGS_DIR, "yolo11n_pose_plate.yaml")
ARTIFACTS_DIR = os.path.join(os.path.dirname(__file__), "..", "artifacts")


def load_and_validate_config(config_path: str = DEFAULT_CONFIG_PATH) -> dict:
    assert os.path.exists(config_path), f"Configuration file not found: {config_path}"
    with open(config_path, "r", encoding="utf-8") as f:
        cfg = yaml.safe_load(f)

    # 1. Keypoint contract validation
    assert cfg.get("kpt_shape") == [4, 3], f"Expected kpt_shape [4, 3], got {cfg.get('kpt_shape')}"
    assert cfg.get("names") == {0: "license_plate"}, f"Expected single class 'license_plate', got {cfg.get('names')}"

    # 2. Hyperparameter validation
    hp = cfg.get("training_hyperparameters", {})
    assert hp.get("imgsz") == 384, f"Target input resolution must be 384x384, got {hp.get('imgsz')}"
    assert hp.get("fliplr") == 0.0 or cfg.get("flip_idx") == [1, 0, 3, 2], (
        "Horizontal flip must be 0.0 or flip_idx must be [1, 0, 3, 2] to prevent clockwise corruption"
    )
    assert hp.get("pose", 0.0) >= 14.0, (
        f"Pose loss gain must be >= 14.0 for sub-pixel corner accuracy, got {hp.get('pose')}"
    )

    return cfg


def run_training_pipeline(config_path: str, dry_run: bool = False):
    print(f"--> Initializing YOLO11n-pose detector training lab with: {config_path}")
    cfg = load_and_validate_config(config_path)
    hp = cfg["training_hyperparameters"]

    print(f"    Input resolution: {hp['imgsz']}x{hp['imgsz']} NCHW")
    print(f"    Keypoints: 4 corners strictly clockwise [TL, TR, BR, BL]")
    print(f"    Loss weights: Pose={hp['pose']}, Box={hp['box']}, Cls={hp['cls']}")
    print(f"    Augmentations: Scale={hp['scale']}, Mosaic={hp['mosaic']}, Fliplr={hp['fliplr']}")

    os.makedirs(os.path.join(ARTIFACTS_DIR, "checkpoints"), exist_ok=True)
    os.makedirs(os.path.join(ARTIFACTS_DIR, "models"), exist_ok=True)

    if dry_run:
        print("\n[SUCCESS] Configuration and training pipeline dry-run validated successfully!")
        return

    # Attempt Ultralytics execution if installed
    try:
        from ultralytics import YOLO
        model = YOLO("yolo11n-pose.pt")
        print("    Ultralytics YOLO engine ready. Beginning training epochs...")
        model.train(
            data=config_path,
            epochs=hp["epochs"],
            batch=hp["batch"],
            imgsz=hp["imgsz"],
            degrees=hp["degrees"],
            perspective=hp["perspective"],
            fliplr=hp["fliplr"],
            mosaic=hp["mosaic"],
            pose=hp["pose"],
            box=hp["box"],
            project=os.path.join(ARTIFACTS_DIR, "runs"),
            name="yolo11n_pose_plate"
        )
    except ImportError:
        print("    Note: 'ultralytics' not installed in this environment. Config verified for GPU training cluster.")


def main():
    parser = argparse.ArgumentParser(description="Train YOLO11n-pose 4-Corner Plate Detector")
    parser.add_argument("--config", default=DEFAULT_CONFIG_PATH, help="Path to YAML config")
    parser.add_argument("--dry-run", action="store_true", help="Validate configuration without training")
    args = parser.parse_args()

    run_training_pipeline(args.config, dry_run=args.dry_run)


if __name__ == "__main__":
    main()
