"""
auto_label_4corners_teacher.py
Teacher-Student automated 4-corner keypoint annotation engine.
Converts 2-point axis-aligned bounding boxes [x_min, y_min, x_max, y_max] into
pixel-accurate 4-corner keypoints with mathematical clockwise sorting:
  Top-Left (KP 0)     = argmin(x + y)
  Top-Right (KP 1)    = argmin(y - x)
  Bottom-Right (KP 2) = argmax(x + y)
  Bottom-Left (KP 3)  = argmax(y - x)
Includes 15% crop margin expansion and an IoU >= 0.92 QA gate.
"""

from typing import List, Optional, Tuple
import cv2
import numpy as np


def sort_corners_clockwise(points: np.ndarray) -> np.ndarray:
    """
    Sorts 4 vertices into strictly clockwise order: [TL, TR, BR, BL].
    Mathematical rule:
      TL (KP 0): argmin(x + y)
      BR (KP 2): argmax(x + y)
      TR (KP 1): argmin(y - x)
      BL (KP 3): argmax(y - x)
    """
    pts = np.asarray(points, dtype=np.float32).reshape(4, 2)
    s = pts[:, 0] + pts[:, 1]
    diff = pts[:, 1] - pts[:, 0]

    tl = pts[np.argmin(s)]
    br = pts[np.argmax(s)]
    tr = pts[np.argmin(diff)]
    bl = pts[np.argmax(diff)]

    return np.array([tl, tr, br, bl], dtype=np.float32)


def expand_bounding_box(
    bbox: Tuple[float, float, float, float],
    img_width: int,
    img_height: int,
    margin_ratio: float = 0.15
) -> Tuple[int, int, int, int]:
    """Expands bounding box by margin_ratio (default +15%) clamped to image boundaries."""
    xmin, ymin, xmax, ymax = bbox
    w = xmax - xmin
    h = ymax - ymin

    new_xmin = max(0, int(xmin - w * margin_ratio))
    new_ymin = max(0, int(ymin - h * margin_ratio))
    new_xmax = min(img_width, int(xmax + w * margin_ratio))
    new_ymax = min(img_height, int(ymax + h * margin_ratio))

    return new_xmin, new_ymin, new_xmax, new_ymax


def fit_quadrilateral_contour(mask: np.ndarray) -> Optional[np.ndarray]:
    """
    Extracts the primary contour from a binary plate mask and reduces it
    to exactly 4 vertices using Douglas-Peucker polygon approximation.
    """
    contours, _ = cv2.findContours(mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    if not contours:
        return None

    # Largest contour by area
    c = max(contours, key=cv2.contourArea)
    if cv2.contourArea(c) < 50:
        return None

    # Douglas-Peucker polygon approximation
    peri = cv2.arcLength(c, True)
    for eps_factor in np.linspace(0.015, 0.08, 15):
        approx = cv2.approxPolyDP(c, eps_factor * peri, True)
        if len(approx) == 4:
            pts = approx.reshape(4, 2)
            return sort_corners_clockwise(pts)

    # Fallback to minimum area rotated rectangle
    rect = cv2.minAreaRect(c)
    box = cv2.boxPoints(rect)
    return sort_corners_clockwise(box)


def compute_mask_quad_iou(mask: np.ndarray, quad_corners: np.ndarray) -> float:
    """Computes Intersection-over-Union (IoU) between ground-truth mask and fitted quadrilateral."""
    h, w = mask.shape[:2]
    quad_mask = np.zeros((h, w), dtype=np.uint8)
    cv2.fillPoly(quad_mask, [quad_corners.astype(np.int32)], 1)

    gt_binary = (mask > 0).astype(np.uint8)
    intersection = np.logical_and(gt_binary, quad_mask).sum()
    union = np.logical_or(gt_binary, quad_mask).sum()

    if union == 0:
        return 0.0
    return float(intersection / union)


class AutoLabelerTeacher:
    """Teacher pipeline that converts bounding boxes to 4-corner keypoint annotations."""

    def __init__(self, min_iou_gate: float = 0.92):
        self.min_iou_gate = min_iou_gate

    def label_plate_from_mask(
        self,
        image_shape: Tuple[int, int],
        mask: np.ndarray
    ) -> Tuple[Optional[np.ndarray], float, bool]:
        """
        Fits 4 corners to mask.
        Returns:
            corners: np.ndarray shape (4, 2) [TL, TR, BR, BL] or None
            iou: float
            auto_pass: bool (True if IoU >= min_iou_gate)
        """
        corners = fit_quadrilateral_contour(mask)
        if corners is None:
            return None, 0.0, False

        iou = compute_mask_quad_iou(mask, corners)
        auto_pass = bool(iou >= self.min_iou_gate)
        return corners, iou, auto_pass

    def export_yolo_pose_label(
        self,
        corners: np.ndarray,
        img_w: int,
        img_h: int,
        class_id: int = 0
    ) -> str:
        """
        Exports YOLO-pose annotation format:
        <class_id> <cx> <cy> <w> <h> <kx0> <ky0> <kv0> ... <kx3> <ky3> <kv3>
        Normalized to [0.0, 1.0]. Visibility kv = 2 (labeled and visible).
        """
        xmin = float(np.min(corners[:, 0]))
        xmax = float(np.max(corners[:, 0]))
        ymin = float(np.min(corners[:, 1]))
        ymax = float(np.max(corners[:, 1]))

        cx = ((xmin + xmax) / 2.0) / img_w
        cy = ((ymin + ymax) / 2.0) / img_h
        w = (xmax - xmin) / img_w
        h = (ymax - ymin) / img_h

        tokens = [str(class_id), f"{cx:.6f}", f"{cy:.6f}", f"{w:.6f}", f"{h:.6f}"]
        for i in range(4):
            kx = corners[i, 0] / img_w
            ky = corners[i, 1] / img_h
            kv = 2 # fully visible
            tokens.extend([f"{kx:.6f}", f"{ky:.6f}", str(kv)])

        return " ".join(tokens)
