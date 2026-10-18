#!/usr/bin/env python3
"""
validate_dataset_integrity.py
Quality Gate A Auditor: Clockwise Keypoint Ordering & Polygon Integrity.
Verifies that 100% of YOLO-pose annotations:
1. Have normalized coordinates in [0.0, 1.0].
2. Form strictly non-self-intersecting quadrilaterals.
3. Obey strict clockwise orientation (TL, TR, BR, BL) via signed Shoelace area.
"""

import argparse
import glob
import os
import sys
from typing import List, Tuple

import numpy as np


def compute_signed_polygon_area(pts: np.ndarray) -> float:
    """
    Computes signed Shoelace area for a polygon in image space (y down).
    Positive area indicates strictly clockwise vertex order.
    """
    x = pts[:, 0]
    y = pts[:, 1]
    return 0.5 * float(np.dot(x, np.roll(y, -1)) - np.dot(y, np.roll(x, -1)))


def do_segments_intersect(p1: np.ndarray, p2: np.ndarray, p3: np.ndarray, p4: np.ndarray) -> bool:
    """Checks if line segment (p1-p2) intersects with (p3-p4)."""
    def ccw(a, b, c):
        return (c[1] - a[1]) * (b[0] - a[0]) > (b[1] - a[1]) * (c[0] - a[0])

    return (ccw(p1, p3, p4) != ccw(p2, p3, p4)) and (ccw(p1, p2, p3) != ccw(p1, p2, p4))


def is_valid_clockwise_quadrilateral(pts: np.ndarray) -> Tuple[bool, str]:
    """
    Audits a 4-vertex polygon [TL, TR, BR, BL].
    Returns (is_valid, reason).
    """
    if pts.shape != (4, 2):
        return False, f"Expected shape (4, 2), got {pts.shape}"

    # Check bounds [0.0, 1.0]
    if np.any(pts < 0.0) or np.any(pts > 1.0):
        return False, "Coordinates out of normalized bounds [0.0, 1.0]"

    # Check non-self-intersection (edges 0-1 vs 2-3, and edges 1-2 vs 3-0)
    if do_segments_intersect(pts[0], pts[1], pts[2], pts[3]):
        return False, "Self-intersecting polygon (edge 0-1 intersects edge 2-3)"
    if do_segments_intersect(pts[1], pts[2], pts[3], pts[0]):
        return False, "Self-intersecting polygon (edge 1-2 intersects edge 3-0)"

    # Check clockwise orientation: signed area must be strictly positive in screen coords
    area = compute_signed_polygon_area(pts)
    if area <= 0.0:
        return False, f"Counter-clockwise or collapsed vertex order (signed area = {area:.6f})"

    return True, "Valid clockwise quadrilateral"


def audit_label_file(file_path: str) -> Tuple[int, int]:
    """Reads a YOLO-pose label file and audits all keypoint annotations."""
    total = 0
    passed = 0
    with open(file_path, "r", encoding="utf-8") as f:
        for line_no, line in enumerate(f, 1):
            tokens = line.strip().split()
            if not tokens:
                continue
            total += 1
            # tokens: class cx cy w h kx0 ky0 kv0 kx1 ky1 kv1 kx2 ky2 kv2 kx3 ky3 kv3
            if len(tokens) != 17:
                print(f"[FAIL] {file_path}:{line_no}: Expected 17 tokens, got {len(tokens)}")
                continue

            kpts = np.array([
                [float(tokens[5]), float(tokens[6])],   # KP 0: TL
                [float(tokens[8]), float(tokens[9])],   # KP 1: TR
                [float(tokens[11]), float(tokens[12])], # KP 2: BR
                [float(tokens[14]), float(tokens[15])]  # KP 3: BL
            ], dtype=np.float32)

            valid, reason = is_valid_clockwise_quadrilateral(kpts)
            if valid:
                passed += 1
            else:
                print(f"[FAIL] {file_path}:{line_no}: {reason}")

    return total, passed


def run_self_test():
    print("\n--> Running Quality Gate A Dataset Integrity Self-Tests...")

    # Case 1: Valid clockwise quadrilateral
    valid_quad = np.array([
        [0.2, 0.4],  # TL
        [0.7, 0.42], # TR
        [0.68, 0.55],# BR
        [0.19, 0.53] # BL
    ], dtype=np.float32)
    is_valid, msg = is_valid_clockwise_quadrilateral(valid_quad)
    assert is_valid, f"Failed on valid quad: {msg}"
    print("    [PASS] Valid clockwise quad correctly accepted")

    # Case 2: Counter-clockwise quadrilateral (TL, BL, BR, TR)
    ccw_quad = valid_quad[[0, 3, 2, 1]]
    is_valid, msg = is_valid_clockwise_quadrilateral(ccw_quad)
    assert not is_valid and "Counter-clockwise" in msg, f"Failed to reject CCW quad: {msg}"
    print("    [PASS] Counter-clockwise quad correctly rejected")

    # Case 3: Self-intersecting bow-tie quad (TL, BR, TR, BL)
    bowtie_quad = valid_quad[[0, 2, 1, 3]]
    is_valid, msg = is_valid_clockwise_quadrilateral(bowtie_quad)
    assert not is_valid and "Self-intersecting" in msg, f"Failed to reject bow-tie quad: {msg}"
    print("    [PASS] Self-intersecting bow-tie quad correctly rejected")

    # Case 4: Out-of-bounds quad
    oob_quad = valid_quad.copy()
    oob_quad[1, 0] = 1.05
    is_valid, msg = is_valid_clockwise_quadrilateral(oob_quad)
    assert not is_valid and "bounds" in msg, f"Failed to reject out-of-bounds quad: {msg}"
    print("    [PASS] Out-of-bounds quad correctly rejected")

    print("\n[SUCCESS] Dataset Integrity Quality Gate passed 100% of self-tests!\n")


def main():
    parser = argparse.ArgumentParser(description="Audit YOLO-pose Keypoint Ordering & Integrity")
    parser.add_argument("--labels-dir", help="Directory containing .txt label files")
    parser.add_argument("--test", action="store_true", help="Run self-tests and exit")
    args = parser.parse_args()

    if args.test or not args.labels_dir:
        run_self_test()
        if not args.labels_dir:
            return

    label_files = glob.glob(os.path.join(args.labels_dir, "**", "*.txt"), recursive=True)
    if not label_files:
        print(f"No label files found in {args.labels_dir}")
        return

    total_all, passed_all = 0, 0
    for f in label_files:
        t, p = audit_label_file(f)
        total_all += t
        passed_all += p

    acc = (passed_all / total_all * 100) if total_all > 0 else 0
    print(f"Audited {total_all} plates: {passed_all} passed ({acc:.1f}%)")
    if passed_all < total_all:
        sys.exit(1)


if __name__ == "__main__":
    main()
