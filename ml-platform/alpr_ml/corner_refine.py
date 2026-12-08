"""
corner_refine.py
Turns an axis-aligned plate box into 4 plate corners [TL, TR, BR, BL] by segmenting the plate
background (Algerian plates: yellow rear, white front) inside the box and fitting a quad.
Used to bootstrap corner labels from box-only datasets; every result says which method won so
approximate labels can be reviewed or down-weighted.
"""

from dataclasses import dataclass

import cv2
import numpy as np

from .geometry import fit_quad_to_mask, mask_quad_iou, validate_quad


@dataclass
class RefinedCorners:
    corners: np.ndarray   # (4, 2) float32, full-image pixels
    method: str           # "yellow", "color22", "color35" or "box" (fallback)
    fit_iou: float        # mask vs fitted quad IoU (0 for the box fallback)


def _box_iou(a, b) -> float:
    x1, y1 = max(a[0], b[0]), max(a[1], b[1])
    x2, y2 = min(a[2], b[2]), min(a[3], b[3])
    inter = max(0.0, x2 - x1) * max(0.0, y2 - y1)
    union = (a[2] - a[0]) * (a[3] - a[1]) + (b[2] - b[0]) * (b[3] - b[1]) - inter
    return inter / union if union > 0 else 0.0


def _plate_masks(crop_rgb: np.ndarray, inner):
    """
    Candidate plate-background masks. The plate colour is learned from the inner part of the box
    (mostly plate background; the dark digits are rejected by taking the brightest half), then
    pixels within a Lab colour distance of it are kept. A fixed yellow mask is a second candidate.
    """
    hsv = cv2.cvtColor(crop_rgb, cv2.COLOR_RGB2HSV)
    h, s, v = hsv[..., 0], hsv[..., 1], hsv[..., 2]
    masks = {"yellow": ((h >= 12) & (h <= 38) & (s >= 70) & (v >= 70)).astype(np.uint8) * 255}

    lab = cv2.cvtColor(crop_rgb, cv2.COLOR_RGB2LAB).astype(np.float32)
    ix1, iy1, ix2, iy2 = inner
    inner_lab = lab[iy1:iy2, ix1:ix2].reshape(-1, 3)
    if len(inner_lab) >= 20:
        bright = inner_lab[inner_lab[:, 0] >= np.median(inner_lab[:, 0])]
        ref = np.median(bright, axis=0)
        dist = np.linalg.norm(lab - ref, axis=-1)
        for t in (22.0, 35.0):
            masks[f"color{int(t)}"] = (dist <= t).astype(np.uint8) * 255
    return masks


def _clean(mask: np.ndarray, crop_h: int) -> np.ndarray:
    # Close over the dark digits so the plate becomes one solid region
    k = max(3, crop_h // 5) | 1
    closed = cv2.morphologyEx(mask, cv2.MORPH_CLOSE, cv2.getStructuringElement(cv2.MORPH_RECT, (k, k)))
    return cv2.morphologyEx(closed, cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_RECT, (3, 3)))


def refine_box_to_corners(image_rgb: np.ndarray, box, margin: float = 0.15) -> RefinedCorners:
    h_img, w_img = image_rgb.shape[:2]
    x1, y1, x2, y2 = [float(v) for v in box]
    x1, y1, x2, y2 = max(0.0, x1), max(0.0, y1), min(float(w_img), x2), min(float(h_img), y2)
    bw, bh = x2 - x1, y2 - y1
    box_corners = np.array([[x1, y1], [x2, y1], [x2, y2], [x1, y2]], dtype=np.float32)
    fallback = RefinedCorners(box_corners, "box", 0.0)
    if bw < 8 or bh < 4:
        return fallback

    cx1, cy1 = int(max(0, x1 - margin * bw)), int(max(0, y1 - margin * bh))
    cx2, cy2 = int(min(w_img, x2 + margin * bw)), int(min(h_img, y2 + margin * bh))
    crop = image_rgb[cy1:cy2, cx1:cx2]
    inner = (int(x1 - cx1 + 0.2 * bw), int(y1 - cy1 + 0.25 * bh), int(x2 - cx1 - 0.2 * bw), int(y2 - cy1 - 0.25 * bh))
    best = None
    for method, mask in _plate_masks(crop, inner).items():
        mask = _clean(mask, crop.shape[0])
        n, labels, stats, _ = cv2.connectedComponentsWithStats(mask)
        if n <= 1:
            continue
        # The component covering the box centre is the plate
        cy, cx = int((y1 + y2) / 2 - cy1), int((x1 + x2) / 2 - cx1)
        comp = labels[min(cy, labels.shape[0] - 1), min(cx, labels.shape[1] - 1)]
        if comp == 0:
            comp = 1 + int(np.argmax(stats[1:, cv2.CC_STAT_AREA]))
        region = (labels == comp).astype(np.uint8) * 255
        quad = fit_quad_to_mask(region)
        if quad is None:
            continue
        full = quad + np.array([cx1, cy1], dtype=np.float32)
        qx1, qy1 = full[:, 0].min(), full[:, 1].min()
        qx2, qy2 = full[:, 0].max(), full[:, 1].max()
        area_ratio = ((qx2 - qx1) * (qy2 - qy1)) / (bw * bh)
        top_w = np.linalg.norm(full[1] - full[0])
        left_h = np.linalg.norm(full[3] - full[0])
        aspect = top_w / max(left_h, 1.0)
        ok_geom = validate_quad(full / [w_img, h_img])[0]
        iou_box = _box_iou((qx1, qy1, qx2, qy2), (x1, y1, x2, y2))
        if not (ok_geom and 0.6 <= area_ratio <= 1.25 and iou_box >= 0.72 and 1.2 <= aspect <= 7.0):
            continue
        fit_iou = mask_quad_iou(region, quad)
        if best is None or fit_iou > best.fit_iou:
            best = RefinedCorners(full.astype(np.float32), method, fit_iou)
    return best if best is not None and best.fit_iou >= 0.85 else fallback
