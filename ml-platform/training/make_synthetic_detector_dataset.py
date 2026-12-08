#!/usr/bin/env python3
"""Writes a synthetic YOLO-pose plate detector dataset (see alpr_ml/synth/scenes.py)."""

import argparse
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from alpr_ml.synth.scenes import SceneGenerator  # noqa: E402


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--out", required=True)
    parser.add_argument("--train", type=int, default=2000)
    parser.add_argument("--val", type=int, default=300)
    parser.add_argument("--seed", type=int, default=0)
    args = parser.parse_args()
    SceneGenerator(seed=args.seed).write_dataset(args.out, args.train, "train")
    SceneGenerator(seed=args.seed + 1).write_dataset(args.out, args.val, "val")
    print(f"wrote {args.train} train + {args.val} val scenes to {args.out}")


if __name__ == "__main__":
    main()
