"""
plate_strings.py
Generates random plate strings that are valid under shared-specs/regional_syntax_rules.json.
Strings are drawn slot by slot from each format's classes and then confirmed by PlateSyntax,
so every generated label is, by construction, accepted by the runtime validator unchanged.
"""

import random
from typing import Optional

from .syntax import PlateSyntax


class PlateStringGenerator:
    def __init__(self, syntax: Optional[PlateSyntax] = None, seed: Optional[int] = None):
        self.syntax = syntax or PlateSyntax.load()
        self.rng = random.Random(seed)

    @property
    def region_codes(self):
        return list(self.syntax.regions)

    def generate(self, region_code: str, max_attempts: int = 1000) -> str:
        region = self.syntax.regions.get(region_code)
        if region is None:
            raise ValueError(f"Unknown region code: {region_code}")
        for _ in range(max_attempts):
            fmt = self.rng.choice(region.formats)
            plate = "".join(self.rng.choice(sorted(region.classes[key].chars)) for key in fmt)
            # The validator must return the string unchanged; otherwise the label would be ambiguous.
            if self.syntax.validate_and_correct(plate, region_code) == plate:
                return plate
        raise RuntimeError(f"Could not generate a valid plate for {region_code} in {max_attempts} attempts")
