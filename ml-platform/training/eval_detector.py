#!/usr/bin/env python3
"""
eval_detector.py
Corner accuracy of a detector ONNX:
  synthetic  held-out generated scenes (exact ground truth): detection rate at the runtime
             threshold and mean / p95 corner error in source pixels;
  --real     a YOLO-pose folder of real photos (images/, labels/): plate hit rate (best detection
             overlaps a labelled plate with box IoU >= 0.5) and corner error, in pixels and in % of
             plate width, on plates whose corners are labelled (visibility 2).
Also used to decide whether the FP16 detector can replace FP32.

  python training/eval_detector.py --model artifacts/models/plate_detector.onnx [--compare other.onnx] [--region DZ]
  python training/eval_detector.py --model m.onnx --real datasets/detector_dz --split val --prefix lpa_
"""

import argparse
import json
import os
import sys

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, os.path.dirname(HERE))
import cv2  # noqa: E402

from alpr_ml.pipeline import Detector  # noqa: E402
from alpr_ml.synth.scenes import SceneGenerator  # noqa: E402
from model_compiler.build_model_manifest import detector_contract  # noqa: E402


def evaluate(model: str, scenes, threshold: float) -> dict:
    det = Detector(model, detector_contract(model))
    errors, found = [], 0
    for s in scenes:
        d = det.detect(s.image, threshold)
        if d is None:
            continue
        found += 1
        errors.append(float(np.linalg.norm(d.corners - s.corners, axis=1).mean()))
    return {
        "model": os.path.basename(model),
        "scenes": len(scenes),
        "detection_rate": found / len(scenes),
        "mean_corner_error_px": float(np.mean(errors)) if errors else None,
        "p95_corner_error_px": float(np.percentile(errors, 95)) if errors else None,
    }


def _box_iou(a, b) -> float:
    ix = max(0.0, min(a[2], b[2]) - max(a[0], b[0]))
    iy = max(0.0, min(a[3], b[3]) - max(a[1], b[1]))
    inter = ix * iy
    union = (a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - inter
    return inter / union if union > 0 else 0.0


def _read_pose_labels(path: str, w: int, h: int):
    """[(box xyxy, corners px (4, 2), corners_known)] from a YOLO-pose label file."""
    plates = []
    with open(path) as f:
        for line in f.read().split("\n"):
            t = line.split()
            if len(t) != 17:
                continue
            cx, cy, bw, bh = (float(v) for v in t[1:5])
            box = ((cx - bw / 2) * w, (cy - bh / 2) * h, (cx + bw / 2) * w, (cy + bh / 2) * h)
            corners = np.array([[float(t[5 + 3 * k]) * w, float(t[6 + 3 * k]) * h] for k in range(4)])
            plates.append((box, corners, all(float(t[7 + 3 * k]) > 0 for k in range(4))))
    return plates


def evaluate_real(model: str, root: str, split: str, prefix: str, threshold: float) -> dict:
    det = Detector(model, detector_contract(model))
    images_dir = os.path.join(root, "images", split)
    names = sorted(n for n in os.listdir(images_dir) if n.startswith(prefix))
    hits, px, rel = 0, [], []
    for name in names:
        image = cv2.cvtColor(cv2.imread(os.path.join(images_dir, name)), cv2.COLOR_BGR2RGB)
        h, w = image.shape[:2]
        plates = _read_pose_labels(os.path.join(root, "labels", split, os.path.splitext(name)[0] + ".txt"), w, h)
        d = det.detect(image, threshold)
        if d is None or not plates:
            continue
        xs, ys = d.corners[:, 0], d.corners[:, 1]
        box = (xs.min(), ys.min(), xs.max(), ys.max())
        iou, (gt_box, gt_corners, known) = max(((_box_iou(box, p[0]), p) for p in plates), key=lambda x: x[0])
        if iou < 0.5:
            continue
        hits += 1
        if known:
            err = float(np.linalg.norm(d.corners - gt_corners, axis=1).mean())
            px.append(err)
            rel.append(100 * err / max(1.0, gt_box[2] - gt_box[0]))
    stat = lambda v, q: round(float(np.percentile(v, q) if q else np.mean(v)), 2) if v else None  # noqa: E731
    return {
        "model": os.path.basename(model), "images": len(names), "hit_rate": hits / max(1, len(names)),
        "corners_labelled_hits": len(px),
        "mean_corner_error_px": stat(px, 0), "p95_corner_error_px": stat(px, 95),
        "mean_corner_error_pct_width": stat(rel, 0), "p95_corner_error_pct_width": stat(rel, 95),
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", required=True)
    parser.add_argument("--compare", help="second model evaluated on the same scenes")
    parser.add_argument("--scenes", type=int, default=200)
    parser.add_argument("--seed", type=int, default=777)
    parser.add_argument("--threshold", type=float, default=0.45)
    parser.add_argument("--region", help="synthetic scenes of one region only (default: any)")
    parser.add_argument("--real", help="YOLO-pose dataset root with images/<split> and labels/<split>")
    parser.add_argument("--split", default="val")
    parser.add_argument("--prefix", default="", help="only images whose file name starts with this")
    parser.add_argument("--out")
    args = parser.parse_args()

    models = list(filter(None, [args.model, args.compare]))
    if args.real:
        report = {"dataset": f"real: {args.real}/images/{args.split}/{args.prefix}*",
                  "results": [evaluate_real(m, args.real, args.split, args.prefix, args.threshold) for m in models]}
    else:
        gen = SceneGenerator(seed=args.seed)
        scenes = [gen.generate(args.region) for _ in range(args.scenes)]
        report = {"dataset": f"synthetic scenes seed={args.seed} region={args.region or 'any'} (not used in training)",
                  "results": [evaluate(m, scenes, args.threshold) for m in models]}
    print(json.dumps(report, indent=2))
    if args.out:
        with open(args.out, "w") as f:
            json.dump(report, f, indent=2)


if __name__ == "__main__":
    main()
