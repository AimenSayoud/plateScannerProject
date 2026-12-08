"""
scenes.py
Composites rendered plates into synthetic camera frames with exact 4-corner labels, producing
YOLO-pose detector training data without any downloaded dataset.

Backgrounds are procedural (gradients, car-body blobs, clutter, distractor text). A detector
trained only on these scenes is a *smoke model*: it proves the pipeline end to end but is not
expected to generalise to real streets. Real data (CCPD, licensed sets) is ingested separately.
"""

import os
import random
from dataclasses import dataclass
from typing import List, Optional, Tuple

import cv2
import numpy as np

from ..geometry import validate_quad, yolo_pose_label
from .degrade import apply, scene_degradation
from .plates import PlateRenderer, RenderedPlate, STYLES


@dataclass
class Scene:
    image: np.ndarray          # H x W x 3 RGB uint8
    corners: np.ndarray        # (4, 2) float32 [TL, TR, BR, BL] in image pixels
    plate: RenderedPlate


def _background(rng: np.random.Generator, w: int, h: int) -> np.ndarray:
    top, bottom = rng.integers(20, 235, 3), rng.integers(20, 235, 3)
    t = np.linspace(0, 1, h)[:, None, None]
    img = (top * (1 - t) + bottom * t).repeat(w, axis=1).astype(np.float32)

    # Car body: a large rounded blob in a car-like colour behind where the plate will sit
    body = tuple(int(c) for c in rng.integers(10, 245, 3))
    cv2.ellipse(img, (int(w * rng.uniform(0.3, 0.7)), int(h * rng.uniform(0.5, 0.8))),
                (int(w * rng.uniform(0.35, 0.6)), int(h * rng.uniform(0.25, 0.45))), 0, 0, 360, body, -1)
    # Clutter: rectangles, lines and circles
    for _ in range(rng.integers(5, 15)):
        color = tuple(int(c) for c in rng.integers(0, 255, 3))
        x0, y0 = int(rng.integers(0, w)), int(rng.integers(0, h))
        shape = rng.integers(0, 3)
        if shape == 0:
            cv2.rectangle(img, (x0, y0), (x0 + int(rng.integers(10, w // 3)), y0 + int(rng.integers(5, h // 4))), color, -1)
        elif shape == 1:
            cv2.line(img, (x0, y0), (int(rng.integers(0, w)), int(rng.integers(0, h))), color, int(rng.integers(1, 6)))
        else:
            cv2.circle(img, (x0, y0), int(rng.integers(5, 40)), color, -1)
    # Distractor text that is not a plate (signs, stickers)
    for _ in range(rng.integers(0, 3)):
        cv2.putText(img, "".join(rng.choice(list("ABCDEFGHJKLMNPRSTUVWXYZ0123456789"), rng.integers(2, 8))),
                    (int(rng.integers(0, w - 60)), int(rng.integers(20, h))), cv2.FONT_HERSHEY_SIMPLEX,
                    float(rng.uniform(0.4, 1.2)), tuple(int(c) for c in rng.integers(0, 255, 3)), int(rng.integers(1, 3)))
    noise = rng.normal(0, 6, img.shape)
    return np.clip(img + noise, 0, 255).astype(np.uint8)


def _place_quad(rng: np.random.Generator, w: int, h: int, plate_w: int, plate_h: int) -> np.ndarray:
    """Random plate quadrilateral: scale, in-plane rotation, perspective (yaw/pitch) and position."""
    target_w = w * rng.uniform(0.15, 0.6)
    scale = target_w / plate_w
    pw, ph = plate_w * scale, plate_h * scale
    quad = np.array([[-pw / 2, -ph / 2], [pw / 2, -ph / 2], [pw / 2, ph / 2], [-pw / 2, ph / 2]])

    # Perspective: shrink one vertical side (yaw) and one horizontal side (pitch)
    yaw, pitch = rng.uniform(-0.3, 0.3), rng.uniform(-0.15, 0.15)
    quad[[1, 2] if yaw > 0 else [0, 3], 1] *= 1 - abs(yaw)
    quad[[2, 3] if pitch > 0 else [0, 1], 0] *= 1 - abs(pitch)

    a = np.deg2rad(rng.uniform(-12, 12))
    rot = np.array([[np.cos(a), -np.sin(a)], [np.sin(a), np.cos(a)]])
    quad = quad @ rot.T

    half = np.abs(quad).max(axis=0)
    cx = rng.uniform(half[0] + 2, w - half[0] - 2)
    cy = rng.uniform(half[1] + 2, h - half[1] - 2)
    return (quad + [cx, cy]).astype(np.float32)


class SceneGenerator:
    def __init__(self, width: int = 640, height: int = 480, seed: Optional[int] = None):
        self.width, self.height = width, height
        self.rng = np.random.default_rng(seed)
        self.renderer = PlateRenderer(seed=int(self.rng.integers(1 << 30)))
        self.degrade = scene_degradation()

    def generate(self, region: Optional[str] = None) -> Scene:
        region = region or str(self.rng.choice(list(STYLES)))
        plate = self.renderer.render(region)
        ph, pw = plate.image.shape[:2]
        image = _background(self.rng, self.width, self.height)

        quad = _place_quad(self.rng, self.width, self.height, pw, ph)
        H = cv2.getPerspectiveTransform(plate.corners, quad)
        warped = cv2.warpPerspective(plate.image, H, (self.width, self.height), flags=cv2.INTER_LINEAR)
        mask = cv2.warpPerspective(np.full((ph, pw), 255, np.uint8), H, (self.width, self.height))
        image = np.where(mask[..., None] > 127, warped, image)
        image = apply(self.degrade, image)
        return Scene(image, quad, plate)

    def write_dataset(self, out_dir: str, count: int, split: str) -> List[str]:
        """Writes `count` scenes as images/<split>/*.jpg + labels/<split>/*.txt (YOLO pose)."""
        img_dir = os.path.join(out_dir, "images", split)
        lbl_dir = os.path.join(out_dir, "labels", split)
        os.makedirs(img_dir, exist_ok=True)
        os.makedirs(lbl_dir, exist_ok=True)
        written = []
        for i in range(count):
            scene = self.generate()
            ok, reason = validate_quad(scene.corners / [self.width, self.height])
            if not ok:
                raise AssertionError(f"generated an invalid label ({reason})")
            stem = f"{split}_{i:06d}"
            cv2.imwrite(os.path.join(img_dir, stem + ".jpg"), cv2.cvtColor(scene.image, cv2.COLOR_RGB2BGR),
                        [cv2.IMWRITE_JPEG_QUALITY, 92])
            with open(os.path.join(lbl_dir, stem + ".txt"), "w") as f:
                f.write(yolo_pose_label(scene.corners, self.width, self.height) + "\n")
            written.append(stem)
        return written
