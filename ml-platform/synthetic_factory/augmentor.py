"""
augmentor.py
Photorealistic degradation pipeline for cropped license plates.
Simulates real-world handheld camera optics, specular headlight/sun flare,
motion blur, low-light sensor noise, and compression artifacts.
"""

import random
from typing import Tuple

import cv2
import numpy as np


class SyntheticPlateAugmentor:
    """Applies camera and environmental degradations to cropped plates."""

    def __init__(self):
        pass

    def apply_motion_blur(self, image: np.ndarray, max_kernel_size: int = 5) -> np.ndarray:
        """Simulates camera shake or moving vehicle motion blur."""
        if random.random() < 0.4:
            size = random.choice([3, max_kernel_size])
            kernel = np.zeros((size, size))
            # Random angle motion blur
            if random.random() > 0.5:
                kernel[int((size - 1) / 2), :] = np.ones(size)
            else:
                kernel[:, int((size - 1) / 2)] = np.ones(size)
            kernel = kernel / size
            return cv2.filter2D(image, -1, kernel)
        return image

    def apply_sun_flare(self, image: np.ndarray) -> np.ndarray:
        """Simulates specular reflection on retroreflective metallic sheeting."""
        if random.random() < 0.35:
            h, w = image.shape[:2]
            flare = image.copy().astype(np.float32)
            center_x = random.randint(10, w - 10)
            center_y = random.randint(10, h - 10)
            radius = random.randint(15, 35)

            # Circular gradient flare mask
            y, x = np.ogrid[:h, :w]
            dist_from_center = np.sqrt((x - center_x) ** 2 + (y - center_y) ** 2)
            mask = np.clip(1.0 - dist_from_center / radius, 0.0, 1.0)
            intensity = random.uniform(80.0, 160.0)

            for c in range(3):
                flare[:, :, c] += mask * intensity
            return np.clip(flare, 0, 255).astype(np.uint8)
        return image

    def apply_sensor_noise(self, image: np.ndarray) -> np.ndarray:
        """Simulates low-light high-ISO camera sensor noise."""
        if random.random() < 0.4:
            noise_sigma = random.uniform(4.0, 12.0)
            noise = np.random.normal(0, noise_sigma, image.shape)
            noisy_image = image.astype(np.float32) + noise
            return np.clip(noisy_image, 0, 255).astype(np.uint8)
        return image

    def apply_jpeg_compression(self, image: np.ndarray) -> np.ndarray:
        """Simulates smartphone camera JPEG encoding artifacts (40-85% quality)."""
        if random.random() < 0.6:
            quality = random.randint(40, 85)
            # Encode and decode using OpenCV
            bgr = cv2.cvtColor(image, cv2.COLOR_RGB2BGR)
            encode_param = [int(cv2.IMWRITE_JPEG_QUALITY), quality]
            _, enc = cv2.imencode(".jpg", bgr, encode_param)
            dec_bgr = cv2.imdecode(enc, cv2.IMREAD_COLOR)
            return cv2.cvtColor(dec_bgr, cv2.COLOR_BGR2RGB)
        return image

    def apply_lighting_variation(self, image: np.ndarray) -> np.ndarray:
        """Simulates shadow, direct sun, or dim parking lot illumination."""
        # Random brightness and contrast adjustment
        alpha = random.uniform(0.7, 1.25) # Contrast
        beta = random.uniform(-25, 25)    # Brightness
        adjusted = cv2.convertScaleAbs(image, alpha=alpha, beta=beta)
        return adjusted

    def augment(self, image: np.ndarray) -> np.ndarray:
        """Applies full degradation pipeline in stochastic sequence."""
        img = self.apply_lighting_variation(image)
        img = self.apply_motion_blur(img)
        img = self.apply_sun_flare(img)
        img = self.apply_sensor_noise(img)
        img = self.apply_jpeg_compression(img)
        return img
