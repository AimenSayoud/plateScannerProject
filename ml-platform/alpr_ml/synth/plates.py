"""
plates.py
Renders fronto-parallel licence plates for every region in the shared spec.

Labels come from PlateStringGenerator, so every rendered string is accepted unchanged by the
runtime validator. Fonts are SIL-OFL condensed faces (see fonts/OFL-*.txt); they approximate,
but are not, the official regional typefaces (FE-Schrift, Charles Wright, ...), which are not
freely licensed.
"""

import os
import random
from dataclasses import dataclass
from typing import List, Optional, Tuple

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

from ..plate_strings import PlateStringGenerator
from ..syntax import PlateSyntax

FONTS_DIR = os.path.join(os.path.dirname(__file__), "fonts")
FONT_FILES = sorted(f for f in os.listdir(FONTS_DIR) if f.endswith(".ttf"))

PLATE_HEIGHT = 110  # render height in pixels for single-line plates (EU plates are 110 mm high)

EU_BLUE = (0, 51, 153)
EU_YELLOW = (255, 204, 0)


@dataclass(frozen=True)
class RegionStyle:
    backgrounds: Tuple[Tuple[int, int, int], ...]
    text_color: Tuple[int, int, int]
    single_aspect: float          # width / height of the single-line plate
    two_line_aspect: Optional[float]  # None when the region has no stacked layout here


STYLES = {
    "PL": RegionStyle(((246, 246, 246),), (15, 15, 15), 520 / 114, 305 / 214),
    "FR": RegionStyle(((246, 246, 246),), (15, 15, 15), 520 / 110, 275 / 200),
    "IT": RegionStyle(((246, 246, 246),), (15, 15, 15), 520 / 110, None),
    "DE": RegionStyle(((246, 246, 246),), (15, 15, 15), 520 / 110, 340 / 200),
    "UK": RegionStyle(((246, 246, 246), (250, 214, 30)), (12, 12, 12), 520 / 111, 279 / 203),
    "DZ": RegionStyle(((246, 246, 246), (245, 205, 40)), (15, 15, 15), 520 / 110, None),
    "ES": RegionStyle(((246, 246, 246),), (15, 15, 15), 520 / 110, None),
    "US": RegionStyle(((240, 242, 246), (250, 250, 250)), (25, 35, 95), 2.0, None),
}


@dataclass
class RenderedPlate:
    image: np.ndarray        # H x W x 3 RGB uint8
    text: str                # label as the validator returns it
    region: str
    two_line: bool
    corners: np.ndarray      # (4, 2) float32 [TL, TR, BR, BL] of the plate in `image`


def display_groups(text: str, region: str, rng: random.Random) -> List[str]:
    """Splits a plate string into the groups printed on the plate (spacing only, no new characters)."""
    if region == "FR":
        return [text[:2], text[2:5], text[5:]]
    if region == "IT":
        return [text[:2], text[2:]]
    if region == "UK":
        return [text[:4], text[4:]]
    if region == "ES":
        return [text[:4], text[4:]]
    if region == "DZ":
        return [text[:-5], text[-5:-2], text[-2:]]
    if region == "PL":
        area = 2 if text[2].isdigit() else 3
        return [text[:area], text[area:]]
    if region == "DE":
        letters = len(text) - len(text.lstrip("ABCDEFGHIJKLMNOPQRSTUVWXYZ"))
        district = rng.randint(max(1, letters - 2), min(3, letters - 1))
        return [text[:district], text[district:letters], text[letters:]]
    return [text]


def two_line_split(groups: List[str], region: str) -> Tuple[str, str]:
    """Upper and lower line of a stacked plate."""
    if region == "DE":
        return "".join(groups[:2]), groups[2]
    if region == "FR":
        return groups[0] + groups[1], groups[2]
    return groups[0], "".join(groups[1:])


class PlateRenderer:
    def __init__(self, syntax: Optional[PlateSyntax] = None, seed: Optional[int] = None):
        self.syntax = syntax or PlateSyntax.load()
        self.rng = random.Random(seed)
        self.strings = PlateStringGenerator(self.syntax, seed=self.rng.randrange(1 << 30))
        self.fonts = [os.path.join(FONTS_DIR, f) for f in FONT_FILES]
        if not self.fonts:
            raise FileNotFoundError(f"No .ttf fonts found in {FONTS_DIR}")

    def render(self, region: str, text: Optional[str] = None, two_line: Optional[bool] = None) -> RenderedPlate:
        style = STYLES[region]
        text = text or self.strings.generate(region)
        if two_line is None:
            two_line = style.two_line_aspect is not None and self.rng.random() < 0.2
        if two_line and style.two_line_aspect is None:
            raise ValueError(f"{region} has no two-line layout")

        groups = display_groups(text, region, self.rng)
        bg = self.rng.choice(style.backgrounds)
        font_path = self.rng.choice(self.fonts)
        euroband = self.syntax.regions[region].euroband_code

        if two_line:
            h = int(PLATE_HEIGHT * 1.9)
            w = int(h * style.two_line_aspect)
        else:
            h = PLATE_HEIGHT
            w = int(h * style.single_aspect)

        canvas = Image.new("RGB", (w, h), bg)
        draw = ImageDraw.Draw(canvas)
        band_w = 0
        if euroband:
            band_w = int(h * (0.36 if not two_line else 0.22))
            self._draw_euroband(draw, band_w, h, euroband, font_path)

        text_box = (band_w + int(h * 0.08), int(h * 0.1), w - int(h * 0.08), h - int(h * 0.1))
        if two_line:
            upper, lower = two_line_split(groups, region)
            mid = (text_box[1] + text_box[3]) // 2
            self._draw_text(canvas, upper, (text_box[0], text_box[1], text_box[2], mid), font_path, style.text_color)
            self._draw_text(canvas, lower, (text_box[0], mid, text_box[2], text_box[3]), font_path, style.text_color)
        else:
            self._draw_text(canvas, self._join_groups(groups, region), text_box, font_path, style.text_color)

        self._draw_frame_and_bolts(draw, w, h)
        image = np.asarray(canvas, dtype=np.uint8).copy()
        corners = np.array([[0, 0], [w, 0], [w, h], [0, h]], dtype=np.float32)
        return RenderedPlate(image, text, region, two_line, corners)

    def _join_groups(self, groups: List[str], region: str) -> str:
        """Group separators as printed: FR uses hyphens; Algerian plates mix spaces and hyphens
        per gap (e.g. 12345 118 16, 014605-110 34, 34253-100-16 in real photos)."""
        if region == "FR":
            return "-".join(groups)
        if region == "DZ":
            out = groups[0]
            for g in groups[1:]:
                out += self.rng.choice((" ", " ", "-")) + g
            return out
        return " ".join(groups)

    def _draw_euroband(self, draw: ImageDraw.ImageDraw, band_w: int, h: int, code: str, font_path: str) -> None:
        draw.rectangle([0, 0, band_w, h], fill=EU_BLUE)
        cx, cy, r = band_w / 2, h * 0.3, band_w * 0.28
        # The UK identifier band carries no EU stars since 2021.
        for k in range(12 if code != "UK" else 0):
            a = 2 * np.pi * k / 12
            x, y, s = cx + r * np.cos(a), cy + r * np.sin(a), max(1.5, band_w * 0.045)
            draw.ellipse([x - s, y - s, x + s, y + s], fill=EU_YELLOW)
        font = ImageFont.truetype(font_path, int(band_w * (0.55 if len(code) <= 2 else 0.42)))
        box = draw.textbbox((0, 0), code, font=font)
        draw.text(((band_w - (box[2] - box[0])) / 2 - box[0], h * 0.62 - box[1]), code, fill=(255, 255, 255), font=font)

    def _draw_text(self, canvas: Image.Image, text: str, box, font_path: str, color) -> None:
        """Draws text filling `box`, with a light/dark offset pair to imitate stamped metal."""
        x0, y0, x1, y1 = box
        bw, bh = x1 - x0, y1 - y0
        font = ImageFont.truetype(font_path, int(bh * 1.25))
        probe = ImageDraw.Draw(canvas).textbbox((0, 0), text, font=font)
        tw, th = probe[2] - probe[0], probe[3] - probe[1]

        layer = Image.new("L", (tw + 8, th + 8), 0)
        ImageDraw.Draw(layer).text((4 - probe[0], 4 - probe[1]), text, fill=255, font=font)
        scale_w = min(bw / layer.width, 1.15 * bh / layer.height)
        target = (max(1, int(layer.width * scale_w)), max(1, int(min(bh, layer.height * scale_w))))
        mask = layer.resize(target, Image.LANCZOS)

        ox = x0 + (bw - mask.width) // 2
        oy = y0 + (bh - mask.height) // 2
        offset = max(1, mask.height // 40)
        shadow = mask.filter(ImageFilter.GaussianBlur(1))
        canvas.paste((70, 70, 70), (ox + offset, oy + offset), shadow.point(lambda v: v // 3))
        canvas.paste((255, 255, 255), (ox - offset, oy - offset), shadow.point(lambda v: v // 4))
        canvas.paste(color, (ox, oy), mask)

    def _draw_frame_and_bolts(self, draw: ImageDraw.ImageDraw, w: int, h: int) -> None:
        draw.rectangle([1, 1, w - 2, h - 2], outline=(30, 30, 30), width=max(2, h // 45))
        if self.rng.random() < 0.7:
            r = max(3, h // 22)
            for bx in (int(w * 0.2), int(w * 0.8)):
                by = int(h * self.rng.choice((0.12, 0.5, 0.88)))
                draw.ellipse([bx - r, by - r, bx + r, by + r], fill=(150, 150, 150), outline=(60, 60, 60))
