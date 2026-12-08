"""
syntax.py
Reference implementation of regional plate syntax validation and homoglyph correction.
The Kotlin RegionalSyntaxValidator implements the same algorithm; both are checked against
shared-specs/conformance/syntax_cases.json.

Algorithm (per region):
  1. Normalise: upper-case, drop spaces, hyphens and dots.
  2. For each format of matching length, keep each character its slot class allows; otherwise
     map it through to_digit (digit slots) or to_letter (letter slots) and keep the mapped
     character if allowed, counting one correction.
  3. Discard candidates that fail a forbidden slice, a numeric slice or the region regex.
  4. Return the candidate with the fewest corrections; ties go to the earlier format.
     An exact reading therefore always beats a corrected one.
Unknown regions fail closed. The "ANY" region only checks length and character set.
"""

import json
import os
import re
from dataclasses import dataclass
from typing import Dict, List, Optional, Tuple

from . import SPECS_DIR

DEFAULT_RULES_PATH = os.path.join(SPECS_DIR, "regional_syntax_rules.json")
ANY_REGION = "ANY"
_STRIP = re.compile(r"[\s\-.]")
_ALNUM = re.compile(r"^[0-9A-Z]+$")


@dataclass(frozen=True)
class SlotClass:
    kind: str
    chars: frozenset


@dataclass(frozen=True)
class Region:
    code: str
    name: str
    classes: Dict[str, SlotClass]
    formats: List[str]
    regex: re.Pattern
    forbidden_slices: List[dict]
    numeric_slices: List[dict]
    euroband_code: Optional[str]


def normalize(raw: str) -> str:
    return _STRIP.sub("", raw).upper()


class PlateSyntax:
    def __init__(self, rules: dict):
        self.rules = rules
        self.to_digit = rules["homoglyph_maps"]["to_digit"]
        self.to_letter = rules["homoglyph_maps"]["to_letter"]
        self.any_min = rules["any_region"]["min_length"]
        self.any_max = rules["any_region"]["max_length"]
        default_classes = {k: SlotClass(v["kind"], frozenset(v["chars"])) for k, v in rules["default_classes"].items()}

        self.regions: Dict[str, Region] = {}
        for r in rules["regions"]:
            classes = dict(default_classes)
            classes.update({k: SlotClass(v["kind"], frozenset(v["chars"])) for k, v in r.get("classes", {}).items()})
            self.regions[r["code"]] = Region(
                code=r["code"],
                name=r["name"],
                classes=classes,
                formats=list(r["formats"]),
                regex=re.compile(r["regex"]),
                forbidden_slices=r.get("forbidden_slices", []),
                numeric_slices=r.get("numeric_slices", []),
                euroband_code=r.get("euroband_code"),
            )

    @classmethod
    def load(cls, path: str = DEFAULT_RULES_PATH) -> "PlateSyntax":
        with open(path, "r", encoding="utf-8") as f:
            return cls(json.load(f))

    def validate_and_correct(self, raw: str, region_code: str) -> Optional[str]:
        text = normalize(raw)
        if region_code == ANY_REGION:
            ok = self.any_min <= len(text) <= self.any_max and _ALNUM.match(text)
            return text if ok else None

        region = self.regions.get(region_code)
        if region is None or not text:
            return None

        best: Optional[str] = None
        best_corrections = len(text) + 1
        for fmt in region.formats:
            if len(fmt) != len(text):
                continue
            result = self._apply_format(text, fmt, region)
            if result is None:
                continue
            candidate, corrections = result
            if corrections < best_corrections and self._passes_constraints(candidate, region):
                best, best_corrections = candidate, corrections
        return best

    def _apply_format(self, text: str, fmt: str, region: Region) -> Optional[Tuple[str, int]]:
        out = []
        corrections = 0
        for ch, class_key in zip(text, fmt):
            slot = region.classes[class_key]
            if ch in slot.chars:
                out.append(ch)
                continue
            if slot.kind == "digit":
                mapped = self.to_digit.get(ch)
            elif slot.kind == "letter":
                mapped = self.to_letter.get(ch)
            else:
                mapped = None
            if mapped is None or mapped not in slot.chars:
                return None
            out.append(mapped)
            corrections += 1
        return "".join(out), corrections

    @staticmethod
    def _passes_constraints(candidate: str, region: Region) -> bool:
        for rule in region.forbidden_slices:
            if candidate[rule["start"]:rule["end"]] in rule["values"]:
                return False
        for rule in region.numeric_slices:
            start = len(candidate) - rule["from_end"]
            value = int(candidate[start:start + rule["length"]])
            if not rule["min"] <= value <= rule["max"]:
                return False
        return region.regex.fullmatch(candidate) is not None
