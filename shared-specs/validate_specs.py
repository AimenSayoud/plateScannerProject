#!/usr/bin/env python3
"""
validate_specs.py
Validates the shared specifications used by both the Python ML platform and the Kotlin engine:
  1. regional_syntax_rules.json against its JSON Schema.
  2. Internal consistency: formats only use defined classes, class characters exist in the
     Latin-37 OCR alphabet, homoglyph targets have the right kind.
  3. Regex agreement: plates generated from every format (honouring slice constraints)
     must fully match the region regex, so the two descriptions can never drift apart.
  4. The alphabet file.
Exits non-zero on the first failure.
"""

import json
import os
import random
import re
import sys

SPECS_DIR = os.path.dirname(os.path.abspath(__file__))
RULES_PATH = os.path.join(SPECS_DIR, "regional_syntax_rules.json")
SCHEMA_PATH = os.path.join(SPECS_DIR, "regional_syntax_rules.schema.json")
LATIN_ALPHABET_PATH = os.path.join(SPECS_DIR, "alphabets", "latin_global_37.txt")
SAMPLES_PER_FORMAT = 200


def load_rules(path: str = RULES_PATH) -> dict:
    with open(path, "r", encoding="utf-8") as f:
        return json.load(f)


def load_alphabet(path: str = LATIN_ALPHABET_PATH) -> str:
    with open(path, "r", encoding="utf-8") as f:
        return f.read().strip()


def validate_schema(rules: dict) -> None:
    import jsonschema

    with open(SCHEMA_PATH, "r", encoding="utf-8") as f:
        schema = json.load(f)
    jsonschema.validate(rules, schema)


def validate_alphabet(alphabet: str) -> None:
    if len(alphabet) != 37 or len(set(alphabet)) != 37 or not alphabet.endswith("_"):
        raise AssertionError("latin_global_37.txt must hold 37 unique characters ending with the pad '_'")


def region_classes(rules: dict, region: dict) -> dict:
    classes = dict(rules["default_classes"])
    classes.update(region.get("classes", {}))
    return classes


def validate_consistency(rules: dict, alphabet: str) -> None:
    for src, dst in rules["homoglyph_maps"]["to_digit"].items():
        if not (src.isalpha() and dst.isdigit()):
            raise AssertionError(f"to_digit {src}->{dst} must map a letter to a digit")
    for src, dst in rules["homoglyph_maps"]["to_letter"].items():
        if not (src.isdigit() and dst.isalpha()):
            raise AssertionError(f"to_letter {src}->{dst} must map a digit to a letter")

    if rules["any_region"]["min_length"] > rules["any_region"]["max_length"]:
        raise AssertionError("any_region min_length exceeds max_length")

    seen = set()
    for region in rules["regions"]:
        code = region["code"]
        if code in seen:
            raise AssertionError(f"duplicate region code {code}")
        seen.add(code)
        re.compile(region["regex"])
        classes = region_classes(rules, region)
        for key, cls in classes.items():
            missing = set(cls["chars"]) - set(alphabet)
            if missing:
                raise AssertionError(f"{code}: class {key} uses characters outside the OCR alphabet: {sorted(missing)}")
            if cls["kind"] == "digit" and not cls["chars"].isdigit():
                raise AssertionError(f"{code}: digit class {key} contains non-digits")
            if cls["kind"] == "letter" and not cls["chars"].isalpha():
                raise AssertionError(f"{code}: letter class {key} contains non-letters")
        if len(set(region["formats"])) != len(region["formats"]):
            raise AssertionError(f"{code}: duplicate formats")
        for fmt in region["formats"]:
            unknown = set(fmt) - set(classes)
            if unknown:
                raise AssertionError(f"{code}: format {fmt} uses undefined classes {sorted(unknown)}")


def _satisfies_slices(plate: str, region: dict) -> bool:
    for rule in region.get("forbidden_slices", []):
        if plate[rule["start"]:rule["end"]] in rule["values"]:
            return False
    for rule in region.get("numeric_slices", []):
        start = len(plate) - rule["from_end"]
        if not rule["min"] <= int(plate[start:start + rule["length"]]) <= rule["max"]:
            return False
    return True


def validate_regex_agreement(rules: dict, seed: int = 7) -> int:
    rng = random.Random(seed)
    checked = 0
    for region in rules["regions"]:
        classes = region_classes(rules, region)
        pattern = re.compile(region["regex"])
        for fmt in region["formats"]:
            generated = 0
            for _ in range(SAMPLES_PER_FORMAT * 20):
                plate = "".join(rng.choice(classes[key]["chars"]) for key in fmt)
                if not _satisfies_slices(plate, region):
                    continue
                if not pattern.fullmatch(plate):
                    raise AssertionError(f"{region['code']}: {plate} (format {fmt}) does not match regex {region['regex']}")
                generated += 1
                checked += 1
                if generated == SAMPLES_PER_FORMAT:
                    break
            if generated == 0:
                raise AssertionError(f"{region['code']}: format {fmt} can never satisfy its slice constraints")
    return checked


def main() -> int:
    try:
        rules = load_rules()
        alphabet = load_alphabet()
        validate_schema(rules)
        validate_alphabet(alphabet)
        validate_consistency(rules, alphabet)
        checked = validate_regex_agreement(rules)
    except Exception as e:
        print(f"[FAIL] {type(e).__name__}: {e}", file=sys.stderr)
        return 1
    print(f"[OK] schema v{rules['schema_version']}, {len(rules['regions'])} regions, "
          f"{checked} generated plates agree with their region regex")
    return 0


if __name__ == "__main__":
    sys.exit(main())
