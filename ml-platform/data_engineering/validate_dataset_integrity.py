#!/usr/bin/env python3
"""Audits every YOLO-pose label under a dataset directory: 4 corners, in bounds, simple, clockwise."""

import argparse
import glob
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
from alpr_ml.geometry import parse_yolo_pose_label, validate_quad  # noqa: E402


def audit(labels_dir: str):
    total, failures = 0, []
    for path in glob.glob(os.path.join(labels_dir, "**", "*.txt"), recursive=True):
        with open(path) as f:
            for n, line in enumerate(f, 1):
                if not line.strip():
                    continue
                total += 1
                try:
                    ok, reason = validate_quad(parse_yolo_pose_label(line))
                except ValueError as e:
                    ok, reason = False, str(e)
                if not ok:
                    failures.append(f"{path}:{n}: {reason}")
    return total, failures


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("labels_dir")
    args = parser.parse_args()
    total, failures = audit(args.labels_dir)
    for f in failures[:50]:
        print("[FAIL]", f)
    print(f"Audited {total} labels: {total - len(failures)} valid")
    sys.exit(1 if failures or total == 0 else 0)


if __name__ == "__main__":
    main()
