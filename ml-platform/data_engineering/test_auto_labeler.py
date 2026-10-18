"""
test_auto_labeler.py
Automated evaluation harness for Teacher-Student 4-corner keypoint annotation pipeline.
"""

import os
import sys
import numpy as np
import pytest

sys.path.insert(0, os.path.dirname(__file__))
from auto_label_4corners_teacher import (
    sort_corners_clockwise,
    expand_bounding_box,
    compute_mask_quad_iou,
    AutoLabelerTeacher
)


def test_sort_corners_clockwise_scrambled():
    # Ground truth clockwise vertices: TL, TR, BR, BL
    canonical = np.array([
        [100.0, 150.0],  # TL
        [280.0, 155.0],  # TR
        [275.0, 210.0],  # BR
        [95.0, 205.0]    # BL
    ], dtype=np.float32)

    # Scramble ordering: [BR, TL, BL, TR]
    scrambled = canonical[[2, 0, 3, 1]]
    sorted_pts = sort_corners_clockwise(scrambled)

    np.testing.assert_allclose(sorted_pts, canonical, atol=1e-5)
    print("    [PASS] Scrambled vertices correctly restored to strict clockwise order [TL, TR, BR, BL]")


def test_bounding_box_expansion():
    bbox = (100.0, 150.0, 200.0, 200.0) # w=100, h=50
    expanded = expand_bounding_box(bbox, img_width=400, img_height=400, margin_ratio=0.15)
    
    # 100 - 15 = 85, 150 - 7.5 = 142.5 -> 142
    # 200 + 15 = 215, 200 + 7.5 = 207.5 -> 207
    assert expanded[0] == 85
    assert expanded[1] == 142
    assert expanded[2] == 215
    assert expanded[3] == 207
    print("    [PASS] 15% margin bounding box expansion arithmetic verified")


def test_mask_fitting_and_yolo_export():
    teacher = AutoLabelerTeacher(min_iou_gate=0.92)
    img_h, img_w = 384, 384

    # Create synthetic binary mask representing skewed plate
    mask = np.zeros((img_h, img_w), dtype=np.uint8)
    gt_quad = np.array([
        [80, 160],   # TL
        [300, 168],  # TR
        [296, 216],  # BR
        [78, 208]    # BL
    ], dtype=np.int32)
    import cv2
    cv2.fillPoly(mask, [gt_quad], 255)

    corners, iou, auto_pass = teacher.label_plate_from_mask((img_h, img_w), mask)

    assert corners is not None, "Failed to fit corners to clean polygon mask"
    assert iou >= 0.95, f"Expected high IoU >= 0.95, got {iou}"
    assert auto_pass is True, "Expected auto_pass to be True for clean polygon"

    # Verify YOLO-pose export string
    label_str = teacher.export_yolo_pose_label(corners, img_w, img_h, class_id=0)
    tokens = label_str.split()
    assert len(tokens) == 17, f"Expected 17 YOLO-pose tokens, got {len(tokens)}"
    assert tokens[0] == "0", "Class ID must be 0 (license_plate)"
    print(f"    [PASS] Fitted corners with IoU {iou:.4f} -> YOLO-pose label exported successfully")


if __name__ == "__main__":
    print("\n--> Running Teacher-Student Auto-Labeler Tests...")
    test_sort_corners_clockwise_scrambled()
    test_bounding_box_expansion()
    test_mask_fitting_and_yolo_export()
    print("\n[SUCCESS] Auto-Labeler passed 100% of tests!")
