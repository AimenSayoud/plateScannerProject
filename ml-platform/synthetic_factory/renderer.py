"""
renderer.py
Procedural Synthetic License Plate Compositor.
Reads regional syntax specifications from shared-specs/regional_syntax_rules.json,
inverts templates to generate valid alphanumeric plate strings, renders base canvas textures,
applies 3D Sobel embossing, mounting bolts, physical frames, and simulates Stage 3
rectification residuals (+-3px corner jitter) before warping to 160x64.
"""

import json
import math
import os
import random
import string
from typing import Dict, List, Optional, Tuple

import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
DEFAULT_SPECS_PATH = os.path.join(REPO_ROOT, "shared-specs", "regional_syntax_rules.json")
FONTS_DIR = os.path.join(os.path.dirname(__file__), "fonts")


class PlateStringGenerator:
    """Generates valid plate strings complying with declarative country syntax rules."""

    def __init__(self, specs_path: str = DEFAULT_SPECS_PATH):
        with open(specs_path, "r", encoding="utf-8") as f:
            self.specs = json.load(f)
        self.regions_map = {r["code"]: r for r in self.specs["regions"]}

    def generate_plate_string(self, region_code: str) -> str:
        region = self.regions_map.get(region_code)
        if not region:
            raise ValueError(f"Unknown region code: {region_code}")

        # Choose a random template
        template = random.choice(region["templates"])
        banned_chars = set(region.get("banned_chars", []))
        valid_letters = [c for c in string.ascii_uppercase if c not in banned_chars]
        valid_digits = list(string.digits)

        # Region-specific generator rules
        if region_code == "PL":
            # Poland: 1st letter Voivodeship, 2-3 letters powiat, rest numbers or mixed
            valid_prefixes = region.get("valid_prefixes", ["W", "K", "P", "D", "E"])
            prefix = random.choice(valid_prefixes)
            # Fill remaining slots
            chars = [prefix]
            for slot_type in template[1:]:
                if slot_type == "L":
                    chars.append(random.choice(valid_letters))
                elif slot_type == "D":
                    chars.append(random.choice(valid_digits))
                else:
                    chars.append(random.choice(valid_letters + valid_digits))
            return "".join(chars)

        elif region_code == "DE":
            # Germany: Leading 2-5 letters, 1-4 digits, optional trailing E or H
            optional_suffixes = region.get("optional_suffixes", ["E", "H"])
            chars = []
            for i, slot in enumerate(template):
                if slot == "L":
                    if i == len(template) - 1 and template[-2] == "D":
                        # Trailing letter after digits must be electric (E) or historic (H)
                        chars.append(random.choice(optional_suffixes))
                    else:
                        chars.append(random.choice(valid_letters))
                elif slot == "D":
                    chars.append(random.choice(valid_digits))
                else:
                    chars.append(random.choice(valid_letters + valid_digits))
            return "".join(chars)

        elif region_code == "DZ":
            # Algeria: Pure numeric (Serial + Type/Year + Wilaya 01-58)
            wilaya = random.randint(1, 58)
            wilaya_str = f"{wilaya:02d}"
            # Template length is 10 or 11
            total_len = len(template)
            serial_len = total_len - 5 # 3 for type/year + 2 for wilaya
            serial = "".join(random.choices(string.digits, k=serial_len))
            type_year = f"{random.randint(100, 299)}"
            return f"{serial}{type_year}{wilaya_str}"

        elif region_code == "UK":
            # UK: 2 letters, 2 digits (age), 3 letters (no I, Q, Z in suffix)
            banned_suffix = set(region.get("banned_suffix_chars", ["I", "Q", "Z"]))
            suffix_letters = [c for c in string.ascii_uppercase if c not in banned_suffix]
            chars = []
            for i, slot in enumerate(template):
                if slot == "L":
                    chars.append(random.choice(suffix_letters if i >= 4 else valid_letters))
                else:
                    chars.append(random.choice(valid_digits))
            return "".join(chars)

        else:
            # Generic template filling obeying banned characters
            chars = []
            for slot in template:
                if slot == "L":
                    chars.append(random.choice(valid_letters))
                elif slot == "D":
                    chars.append(random.choice(valid_digits))
                else:
                    chars.append(random.choice(valid_letters + valid_digits))
            return "".join(chars)


class ProceduralPlateCompositor:
    """Renders photorealistic cropped license plates with 3D embossing & Stage 3 residual jitter."""

    def __init__(self, specs_path: str = DEFAULT_SPECS_PATH):
        self.string_gen = PlateStringGenerator(specs_path)
        self.font = ImageFont.load_default()

    def _get_regional_colors(self, region_code: str) -> Tuple[Tuple[int, int, int], Tuple[int, int, int], bool]:
        """Returns (background_rgb, text_rgb, has_euroband)."""
        if region_code == "DZ":
            # Algerian plates: Yellow rear / White front, black text, no Euroband
            is_yellow = random.random() > 0.4
            bg = (245, 215, 30) if is_yellow else (240, 240, 240)
            return bg, (15, 15, 15), False
        elif region_code == "UK":
            # UK: Yellow rear (70%) or White front (30%)
            is_yellow = random.random() > 0.3
            bg = (250, 220, 25) if is_yellow else (245, 245, 245)
            return bg, (10, 10, 10), True
        elif region_code == "US":
            # US: White/light background, blue or black text, no Euroband
            return (240, 242, 245), (20, 30, 80), False
        else:
            # Standard European (PL, FR, DE, IT, ES): White reflective, black text, Blue Euroband
            return (248, 248, 248), (12, 12, 12), True

    def _apply_directional_sobel_emboss(self, text_mask_np: np.ndarray) -> np.ndarray:
        """Applies a 3x3 directional Sobel bevel to create a stamped sheet-metal effect."""
        kernel_x = np.array([[-1, 0, 1], [-2, 0, 2], [-1, 0, 1]], dtype=np.float32)
        kernel_y = np.array([[-1, -2, -1], [0, 0, 0], [1, 2, 1]], dtype=np.float32)

        grad_x = cv2.filter2D(text_mask_np.astype(np.float32), -1, kernel_x)
        grad_y = cv2.filter2D(text_mask_np.astype(np.float32), -1, kernel_y)

        # 45-degree directional light source
        emboss = (grad_x + grad_y) * 0.35
        return emboss

    def _render_plate_canvas(self, text: str, region_code: str) -> np.ndarray:
        """Renders the high-resolution fronto-parallel canvas (320x80) before perturbation."""
        canvas_w, canvas_h = 320, 80
        bg_rgb, text_rgb, has_euroband = self._get_regional_colors(region_code)

        # 1. Base canvas with subtle noise / gradient
        canvas = np.full((canvas_h, canvas_w, 3), bg_rgb, dtype=np.uint8)
        noise = np.random.normal(0, 4.0, (canvas_h, canvas_w, 3)).astype(np.int16)
        canvas = np.clip(canvas.astype(np.int16) + noise, 0, 255).astype(np.uint8)

        # 2. Draw border frame
        border_color = (25, 25, 25)
        cv2.rectangle(canvas, (2, 2), (canvas_w - 3, canvas_h - 3), border_color, thickness=2)

        # 3. Draw Euroband if applicable
        start_x = 10
        if has_euroband:
            euro_w = 32
            cv2.rectangle(canvas, (3, 3), (euro_w, canvas_h - 4), (160, 45, 10), -1) # Blue band (BGR in OpenCV: B=160, G=45, R=10)
            cv2.putText(canvas, region_code[:2], (7, canvas_h - 15), cv2.FONT_HERSHEY_SIMPLEX, 0.45, (255, 255, 255), 1, cv2.LINE_AA)
            start_x = euro_w + 12

        # 4. Text mask for embossing
        text_mask = np.zeros((canvas_h, canvas_w), dtype=np.uint8)

        # Format string display (e.g. adding spacing for readability)
        display_text = text
        if region_code == "FR" and len(text) == 7:
            display_text = f"{text[:2]}-{text[2:5]}-{text[5:]}"
        elif region_code == "PL" and len(text) >= 6:
            display_text = f"{text[:2]} {text[2:]}"
        elif region_code == "DZ" and len(text) >= 10:
            display_text = f"{text[:-5]} {text[-5:-2]} {text[-2:]}"

        # Draw glyphs on text mask
        font_scale = 1.05
        thickness = 2
        (text_w, text_h), baseline = cv2.getTextSize(display_text, cv2.FONT_HERSHEY_DUPLEX, font_scale, thickness)
        
        # Center horizontally in available area
        avail_w = canvas_w - start_x - 10
        x_pos = start_x + max(4, (avail_w - text_w) // 2)
        y_pos = (canvas_h + text_h) // 2 - 2

        cv2.putText(text_mask, display_text, (x_pos, y_pos), cv2.FONT_HERSHEY_DUPLEX, font_scale, 255, thickness, cv2.LINE_AA)

        # 5. Apply 3D Sobel embossing to the canvas
        emboss_map = self._apply_directional_sobel_emboss(text_mask)
        for c in range(3):
            ch_data = canvas[:, :, c].astype(np.float32)
            # Where text exists, set to text color with emboss highlight
            mask_norm = text_mask.astype(np.float32) / 255.0
            ch_data = ch_data * (1.0 - mask_norm) + (text_rgb[c] + emboss_map) * mask_norm
            canvas[:, :, c] = np.clip(ch_data, 0, 255).astype(np.uint8)

        # 6. Composite 2 to 4 mounting screw caps / hex bolts
        num_bolts = random.choice([2, 4])
        bolt_radius = random.randint(3, 4)
        bolt_coords = []
        if num_bolts == 2:
            bolt_coords = [(start_x + 12, canvas_h // 2), (canvas_w - 18, canvas_h // 2)]
        else:
            bolt_coords = [
                (start_x + 10, 14), (canvas_w - 16, 14),
                (start_x + 10, canvas_h - 14), (canvas_w - 16, canvas_h - 14)
            ]

        for bx, by in bolt_coords:
            # Metallic screw head: dark ring + bright center reflection
            cv2.circle(canvas, (bx, by), bolt_radius, (60, 60, 60), -1)
            cv2.circle(canvas, (bx, by), bolt_radius - 1, (180, 180, 180), -1)
            cv2.circle(canvas, (bx - 1, by - 1), 1, (240, 240, 240), -1)

        return canvas

    def render_and_crop(
        self,
        region_code: str,
        output_size: Tuple[int, int] = (160, 64),
        jitter_px: float = 3.0
    ) -> Tuple[np.ndarray, str]:
        """
        Renders a plate and applies Stage 3 rectification residual modeling (+-jitter_px).
        Returns:
            rectified_crop: np.ndarray shape (64, 160, 3) in RGB
            plate_string: The ground truth string (e.g. 'KR4829A')
        """
        plate_str = self.string_gen.generate_plate_string(region_code)
        canvas = self._render_plate_canvas(plate_str, region_code)
        h, w = canvas.shape[:2]

        # 4 ground truth source corners: [TL, TR, BR, BL]
        src_corners = np.array([
            [0.0, 0.0],
            [float(w), 0.0],
            [float(w), float(h)],
            [0.0, float(h)]
        ], dtype=np.float32)

        # Simulate Stage 1 keypoint detector jitter (+-jitter_px)
        jitter = np.random.uniform(-jitter_px, jitter_px, size=(4, 2)).astype(np.float32)
        perturbed_src = src_corners + jitter

        # Destination rectangle: exactly output_size (width, height)
        out_w, out_h = output_size
        dst_corners = np.array([
            [0.0, 0.0],
            [float(out_w), 0.0],
            [float(out_w), float(out_h)],
            [0.0, float(out_h)]
        ], dtype=np.float32)

        # Homography perspective warp modeling the exact OpenCV unwarping stage
        H = cv2.getPerspectiveTransform(perturbed_src, dst_corners)
        rectified_crop = cv2.warpPerspective(canvas, H, (out_w, out_h), flags=cv2.INTER_LINEAR, borderMode=cv2.BORDER_REPLICATE)

        # Convert BGR to RGB
        rectified_crop_rgb = cv2.cvtColor(rectified_crop, cv2.COLOR_BGR2RGB)
        return rectified_crop_rgb, plate_str
