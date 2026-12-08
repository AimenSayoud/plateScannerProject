"""
geometry.py
Plate quadrilateral geometry shared by labelling, synthetic data and evaluation.
Corner order everywhere is clockwise in image space (y down): TL, TR, BR, BL.
"""

from typing import Optional, Tuple

import cv2
import numpy as np


def sort_corners_clockwise(points: np.ndarray) -> np.ndarray:
    """
    Orders 4 vertices clockwise starting at the top-left one.
    Sorting by angle around the centroid stays correct for any rotation; the start vertex is
    the one with the smallest x + y (closest to the image origin).
    """
    pts = np.asarray(points, dtype=np.float64).reshape(4, 2)
    center = pts.mean(axis=0)
    # In image space (y down) increasing atan2 angle is clockwise on screen.
    angles = np.arctan2(pts[:, 1] - center[1], pts[:, 0] - center[0])
    ordered = pts[np.argsort(angles)]
    start = int(np.argmin(ordered.sum(axis=1)))
    return np.roll(ordered, -start, axis=0).astype(np.float32)


def signed_area(pts: np.ndarray) -> float:
    """Shoelace area; positive for clockwise order in image space (y down)."""
    x, y = pts[:, 0], pts[:, 1]
    return 0.5 * float(np.dot(x, np.roll(y, -1)) - np.dot(y, np.roll(x, -1)))


def _segments_intersect(p1, p2, p3, p4) -> bool:
    def ccw(a, b, c):
        return (c[1] - a[1]) * (b[0] - a[0]) > (b[1] - a[1]) * (c[0] - a[0])
    return (ccw(p1, p3, p4) != ccw(p2, p3, p4)) and (ccw(p1, p2, p3) != ccw(p1, p2, p4))


def validate_quad(pts: np.ndarray, normalized: bool = True) -> Tuple[bool, str]:
    """Checks a [TL, TR, BR, BL] quad: in bounds, simple (non self-intersecting) and clockwise."""
    pts = np.asarray(pts, dtype=np.float64)
    if pts.shape != (4, 2):
        return False, f"expected shape (4, 2), got {pts.shape}"
    if normalized and (np.any(pts < 0.0) or np.any(pts > 1.0)):
        return False, "coordinates outside [0, 1]"
    if _segments_intersect(pts[0], pts[1], pts[2], pts[3]) or _segments_intersect(pts[1], pts[2], pts[3], pts[0]):
        return False, "self-intersecting quadrilateral"
    area = signed_area(pts)
    if area <= 0.0:
        return False, f"counter-clockwise or degenerate (signed area {area:.6f})"
    return True, "ok"


def expand_bounding_box(bbox, img_width: int, img_height: int, margin_ratio: float = 0.15) -> Tuple[int, int, int, int]:
    """Grows (xmin, ymin, xmax, ymax) by margin_ratio on every side, clamped to the image."""
    xmin, ymin, xmax, ymax = bbox
    w, h = xmax - xmin, ymax - ymin
    return (
        max(0, int(xmin - w * margin_ratio)),
        max(0, int(ymin - h * margin_ratio)),
        min(img_width, int(xmax + w * margin_ratio)),
        min(img_height, int(ymax + h * margin_ratio)),
    )


def fit_quad_to_mask(mask: np.ndarray, min_area: float = 50.0) -> Optional[np.ndarray]:
    """Reduces the largest contour of a binary plate mask to 4 clockwise corners."""
    contours, _ = cv2.findContours(mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
    if not contours:
        return None
    c = max(contours, key=cv2.contourArea)
    if cv2.contourArea(c) < min_area:
        return None
    perimeter = cv2.arcLength(c, True)
    for eps in np.linspace(0.015, 0.08, 15):
        approx = cv2.approxPolyDP(c, eps * perimeter, True)
        if len(approx) == 4:
            return sort_corners_clockwise(approx.reshape(4, 2))
    return sort_corners_clockwise(cv2.boxPoints(cv2.minAreaRect(c)))


def mask_quad_iou(mask: np.ndarray, quad: np.ndarray) -> float:
    quad_mask = np.zeros(mask.shape[:2], dtype=np.uint8)
    cv2.fillPoly(quad_mask, [np.round(quad).astype(np.int32)], 1)
    gt = mask > 0
    union = np.logical_or(gt, quad_mask).sum()
    return float(np.logical_and(gt, quad_mask).sum() / union) if union else 0.0


def yolo_pose_label(corners: np.ndarray, img_w: int, img_h: int, class_id: int = 0, visibility: int = 2) -> str:
    """
    One YOLO-pose line: class cx cy w h then (x y v) per corner, all normalised.
    visibility 2 = labelled corner; 0 = corner unknown (Ultralytics masks its keypoint loss, so
    the box still trains the detector while uncertain corners teach nothing).
    """
    xs, ys = corners[:, 0], corners[:, 1]
    xmin, xmax, ymin, ymax = xs.min(), xs.max(), ys.min(), ys.max()
    tokens = [
        str(class_id),
        f"{(xmin + xmax) / 2 / img_w:.6f}", f"{(ymin + ymax) / 2 / img_h:.6f}",
        f"{(xmax - xmin) / img_w:.6f}", f"{(ymax - ymin) / img_h:.6f}",
    ]
    for x, y in corners:
        tokens += [f"{x / img_w:.6f}", f"{y / img_h:.6f}", str(visibility)]
    return " ".join(tokens)


def parse_yolo_pose_label(line: str) -> np.ndarray:
    """Returns the 4 normalised corners of a YOLO-pose label line."""
    t = line.split()
    if len(t) != 17:
        raise ValueError(f"expected 17 tokens, got {len(t)}")
    return np.array([[float(t[5 + 3 * k]), float(t[6 + 3 * k])] for k in range(4)], dtype=np.float64)
