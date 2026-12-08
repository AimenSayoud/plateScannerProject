"""
degrade.py
Camera degradations applied to synthetic plates and scenes (Albumentations).
"""

import albumentations as A
import numpy as np


def plate_degradation() -> A.Compose:
    """Degradations for a rectified plate crop: what Stage 4 sees after imperfect capture."""
    return A.Compose([
        A.RandomBrightnessContrast(brightness_limit=0.3, contrast_limit=0.3, p=0.8),
        A.OneOf([
            A.MotionBlur(blur_limit=(3, 7)),
            A.GaussianBlur(blur_limit=(3, 5)),
            A.Defocus(radius=(1, 3)),
        ], p=0.5),
        A.GaussNoise(std_range=(0.01, 0.06), p=0.4),
        A.RandomShadow(shadow_roi=(0, 0, 1, 1), num_shadows_limit=(1, 2), p=0.2),
        A.Downscale(scale_range=(0.4, 0.9), p=0.3),
        A.ImageCompression(quality_range=(40, 90), p=0.5),
    ])


def scene_degradation() -> A.Compose:
    """Degradations for a whole camera frame (detector input). Geometry is left untouched
    because corner labels are computed before this step."""
    return A.Compose([
        A.RandomBrightnessContrast(brightness_limit=0.35, contrast_limit=0.35, p=0.8),
        A.HueSaturationValue(hue_shift_limit=10, sat_shift_limit=25, val_shift_limit=20, p=0.4),
        A.OneOf([A.MotionBlur(blur_limit=(3, 9)), A.GaussianBlur(blur_limit=(3, 7))], p=0.4),
        A.GaussNoise(std_range=(0.01, 0.05), p=0.4),
        A.RandomSunFlare(flare_roi=(0, 0, 1, 0.5), src_radius=80, num_flare_circles_range=(2, 5), p=0.1),
        A.ImageCompression(quality_range=(45, 95), p=0.5),
    ])


def apply(pipeline: A.Compose, image: np.ndarray) -> np.ndarray:
    return pipeline(image=image)["image"]
