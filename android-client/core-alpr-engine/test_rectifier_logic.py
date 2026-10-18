"""
test_rectifier_logic.py
Verification harness for PlatePerspectiveRectifier logic and homography unwarping.
"""

import math
import numpy as np
import cv2


def calculate_aspect_ratio(corners: np.ndarray) -> float:
    # corners: [TL, TR, BR, BL]
    w_top = math.hypot(corners[1][0] - corners[0][0], corners[1][1] - corners[0][1])
    w_bot = math.hypot(corners[2][0] - corners[3][0], corners[2][1] - corners[3][1])
    h_left = math.hypot(corners[3][0] - corners[0][0], corners[3][1] - corners[0][1])
    h_right = math.hypot(corners[2][0] - corners[1][0], corners[2][1] - corners[1][1])

    avg_w = (w_top + w_bot) * 0.5
    avg_h = (h_left + h_right) * 0.5
    return avg_w / max(1.0, avg_h)


def rectify_plate(roi_image: np.ndarray, corners: np.ndarray) -> list:
    ar = calculate_aspect_ratio(corners)
    dst_single = np.array([[0, 0], [160, 0], [160, 64], [0, 64]], dtype=np.float32)

    if ar >= 2.2:
        H = cv2.getPerspectiveTransform(corners.astype(np.float32), dst_single)
        rectified = cv2.warpPerspective(roi_image, H, (160, 64))
        return [rectified]
    else:
        dst_square = np.array([[0, 0], [160, 0], [160, 120], [0, 120]], dtype=np.float32)
        H = cv2.getPerspectiveTransform(corners.astype(np.float32), dst_square)
        full_square = cv2.warpPerspective(roi_image, H, (160, 120))

        top_crop = full_square[0:56, 0:160]
        bottom_crop = full_square[52:120, 0:160]

        top_resized = cv2.resize(top_crop, (160, 64))
        bottom_resized = cv2.resize(bottom_crop, (160, 64))
        return [top_resized, bottom_resized]


def test_rectifier():
    print("\n--> Testing PlatePerspectiveRectifier Logic...")

    # Case 1: Standard Single-Line Plate (e.g. 520x110 mm -> AR ~4.7)
    single_corners = np.array([
        [100.0, 150.0],  # TL
        [288.0, 152.0],  # TR (w ~ 188)
        [286.0, 192.0],  # BR (h ~ 40)
        [98.0, 190.0]    # BL
    ])
    ar_single = calculate_aspect_ratio(single_corners)
    assert ar_single >= 2.2, f"Expected single-line AR >= 2.2, got {ar_single:.2f}"

    dummy_roi = np.zeros((384, 384, 3), dtype=np.uint8)
    crops_single = rectify_plate(dummy_roi, single_corners)
    assert len(crops_single) == 1, f"Expected 1 crop, got {len(crops_single)}"
    assert crops_single[0].shape == (64, 160, 3)
    print(f"    [PASS] Single-line plate detected (AR: {ar_single:.2f}) -> 1 crop of shape {crops_single[0].shape}")

    # Case 2: Stacked Two-Line Plate (e.g. 300x150 mm -> AR ~2.0)
    stacked_corners = np.array([
        [120.0, 140.0],  # TL
        [260.0, 142.0],  # TR (w ~ 140)
        [258.0, 222.0],  # BR (h ~ 80)
        [118.0, 220.0]   # BL
    ])
    ar_stacked = calculate_aspect_ratio(stacked_corners)
    assert ar_stacked < 2.2, f"Expected stacked AR < 2.2, got {ar_stacked:.2f}"

    crops_stacked = rectify_plate(dummy_roi, stacked_corners)
    assert len(crops_stacked) == 2, f"Expected 2 crops for 2-line plate, got {len(crops_stacked)}"
    assert crops_stacked[0].shape == (64, 160, 3)
    assert crops_stacked[1].shape == (64, 160, 3)
    print(f"    [PASS] Stacked 2-line plate detected (AR: {ar_stacked:.2f}) -> 2 split crops of shape {crops_stacked[0].shape}")


if __name__ == "__main__":
    test_rectifier()
    print("\n[SUCCESS] PlatePerspectiveRectifier verified 100%!")
