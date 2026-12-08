"""
preprocess.py
Preprocessing shared with the Kotlin engine (core-alpr-engine/.../preprocess). Any change here
must be mirrored there; the golden parity test fails otherwise.
"""

from dataclasses import dataclass

import cv2
import numpy as np


@dataclass(frozen=True)
class LetterboxTransform:
    scale: float
    pad_left: int
    pad_top: int

    def to_source(self, xy: np.ndarray) -> np.ndarray:
        return (np.asarray(xy, dtype=np.float64) - [self.pad_left, self.pad_top]) / self.scale


def letterbox_transform(src_w: int, src_h: int, size: int) -> LetterboxTransform:
    """Ultralytics LetterBox(center=True) geometry. Python round() is half-to-even, as is Kotlin's round()."""
    r = min(size / src_h, size / src_w)
    new_w, new_h = round(src_w * r), round(src_h * r)
    dw, dh = (size - new_w) / 2, (size - new_h) / 2
    return LetterboxTransform(r, round(dw - 0.1), round(dh - 0.1))


def letterbox(image: np.ndarray, size: int, pad_value: int = 114):
    h, w = image.shape[:2]
    t = letterbox_transform(w, h, size)
    new_w, new_h = round(w * t.scale), round(h * t.scale)
    if (new_w, new_h) != (w, h):
        image = cv2.resize(image, (new_w, new_h), interpolation=cv2.INTER_LINEAR)
    out = cv2.copyMakeBorder(image, t.pad_top, size - new_h - t.pad_top, t.pad_left, size - new_w - t.pad_left,
                             cv2.BORDER_CONSTANT, value=(pad_value,) * 3)
    return out, t


def to_nchw_float(image_rgb: np.ndarray) -> np.ndarray:
    """HWC uint8 RGB -> [1, C, H, W] float32 in [0, 1]."""
    return (image_rgb.astype(np.float32) / 255.0).transpose(2, 0, 1)[None]


DEFAULT_WIDTH_EXPANSION = 0.08
DEFAULT_HEIGHT_EXPANSION = 0.02
STILL_MULTI_MARGINS = (
    (0.00, 0.00),
    (0.08, 0.02),
    (0.16, 0.04),
    (0.24, 0.05),
)


def expand_quad(
    corners: np.ndarray,
    width_expansion: float = DEFAULT_WIDTH_EXPANSION,
    height_expansion: float = DEFAULT_HEIGHT_EXPANSION,
) -> np.ndarray:
    """
    Expands a clockwise [TL, TR, BR, BL] plate quad outward along its local horizontal
    (TL->TR, BL->BR) and vertical (TL->BL, TR->BR) edge vectors.
    width_expansion=0.08 grows total width by +8% (4% left, 4% right);
    height_expansion=0.02 grows total height by +2% (1% top, 1% bottom).
    Mirrored in Kotlin by PlateQuadExpander.expand.
    """
    pts = np.asarray(corners, dtype=np.float64).reshape(4, 2)
    if width_expansion == 0.0 and height_expansion == 0.0:
        return pts.astype(np.float32)
    tl, tr, br, bl = pts[0], pts[1], pts[2], pts[3]
    hx = width_expansion * 0.5
    hy = height_expansion * 0.5
    u_top = tr - tl
    u_bot = br - bl
    v_left = bl - tl
    v_right = br - tr
    expanded = np.array(
        [
            tl - hx * u_top - hy * v_left,
            tr + hx * u_top - hy * v_right,
            br + hx * u_bot + hy * v_right,
            bl - hx * u_bot + hy * v_left,
        ],
        dtype=np.float32,
    )
    return expanded


def rectify(image_rgb: np.ndarray, corners: np.ndarray, width: int, height: int) -> np.ndarray:
    """Warps the plate quad [TL, TR, BR, BL] straight to width x height (two-line plates stay whole)."""
    dst = np.array([[0, 0], [width, 0], [width, height], [0, height]], dtype=np.float32)
    H = cv2.getPerspectiveTransform(np.asarray(corners, dtype=np.float32), dst)
    return cv2.warpPerspective(image_rgb, H, (width, height), flags=cv2.INTER_LINEAR)
