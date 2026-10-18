#!/usr/bin/env python3
"""
validate_specs.py
Automated validator for shared specifications across Python and Android stacks.
Verifies JSON schemas, homoglyph mapping consistency, alphabet vocabularies,
and regional regex compilation.
"""

import json
import os
import re
import sys

SPECS_DIR = os.path.dirname(os.path.abspath(__file__))
REGIONAL_RULES_PATH = os.path.join(SPECS_DIR, "regional_syntax_rules.json")
LATIN_ALPHABET_PATH = os.path.join(SPECS_DIR, "alphabets", "latin_global_37.txt")
GOLDEN_MANIFEST_PATH = os.path.join(SPECS_DIR, "golden-test-suite", "expected_outputs.json")


def validate_regional_rules():
    print("--> Validating regional_syntax_rules.json...")
    assert os.path.exists(REGIONAL_RULES_PATH), f"Missing {REGIONAL_RULES_PATH}"
    with open(REGIONAL_RULES_PATH, "r", encoding="utf-8") as f:
        data = json.load(f)

    assert data.get("schema_version") == "3.0", "Expected schema_version '3.0'"
    assert "homoglyph_maps" in data, "Missing 'homoglyph_maps'"
    assert "regions" in data, "Missing 'regions'"

    # Homoglyphs validation
    to_digit = data["homoglyph_maps"].get("to_digit", {})
    to_letter = data["homoglyph_maps"].get("to_letter", {})
    assert len(to_digit) > 0, "to_digit homoglyph map cannot be empty"
    assert len(to_letter) > 0, "to_letter homoglyph map cannot be empty"

    for char, target in to_digit.items():
        assert target.isdigit(), f"to_digit mapping for '{char}' must be a digit, got '{target}'"
    for char, target in to_letter.items():
        assert target.isalpha(), f"to_letter mapping for '{char}' must be a letter, got '{target}'"

    print(f"    Loaded {len(to_digit)} to_digit and {len(to_letter)} to_letter homoglyph pairs.")

    # Regions validation
    regions = data["regions"]
    assert len(regions) >= 6, f"Expected at least 6 core regions, got {len(regions)}"
    seen_codes = set()
    for reg in regions:
        code = reg.get("code")
        assert code and code not in seen_codes, f"Duplicate or missing code '{code}'"
        seen_codes.add(code)
        assert reg.get("name"), f"Region {code} missing name"
        assert reg.get("ocr_pack"), f"Region {code} missing ocr_pack"
        assert reg.get("templates"), f"Region {code} missing templates"

        # Regex check
        regex_str = reg.get("regex")
        if regex_str:
            try:
                re.compile(regex_str)
            except re.error as e:
                raise AssertionError(f"Invalid regex for region {code}: {regex_str} - {e}")

        # Check template slot types
        for t in reg["templates"]:
            for slot_char in t:
                assert slot_char in ("L", "D", "A"), f"Unknown template char '{slot_char}' in region {code}"

        print(f"    [OK] Region: {code} ({reg['name']}) - {len(reg['templates'])} templates")

    return data


def validate_alphabets():
    print("\n--> Validating alphabet specifications...")
    assert os.path.exists(LATIN_ALPHABET_PATH), f"Missing {LATIN_ALPHABET_PATH}"
    with open(LATIN_ALPHABET_PATH, "r", encoding="utf-8") as f:
        content = f.read().strip()

    assert len(content) == 37, f"Expected 37 chars in latin_global_37.txt, got {len(content)}"
    assert content.endswith("_"), "Expected latin alphabet to end with pad character '_'"
    assert len(set(content)) == 37, "latin alphabet contains duplicate characters"
    print(f"    [OK] latin_global_37.txt has {len(content)} unique characters.")


def validate_golden_manifest():
    print("\n--> Validating golden-test-suite manifest...")
    assert os.path.exists(GOLDEN_MANIFEST_PATH), f"Missing {GOLDEN_MANIFEST_PATH}"
    with open(GOLDEN_MANIFEST_PATH, "r", encoding="utf-8") as f:
        manifest = json.load(f)

    assert manifest.get("suite_version") == "3.0", "Expected suite_version '3.0'"
    gates = manifest.get("acceptance_gates", {})
    assert gates.get("max_mean_keypoint_error_px") == 2.2
    assert gates.get("min_exact_ocr_accuracy") == 0.97
    assert gates.get("max_tensor_numerical_diff") == 0.0001

    cases = manifest.get("canonical_test_cases", [])
    assert len(cases) >= 5, f"Expected at least 5 canonical cases, got {len(cases)}"
    for c in cases:
        corners = c["ground_truth_corners_384"]
        assert len(corners) == 4, f"Case {c['id']} must have 4 corners [TL, TR, BR, BL]"
        # Clockwise check: TL, TR, BR, BL
        tl, tr, br, bl = corners
        assert tl[0] < tr[0], f"Case {c['id']}: TL x must be < TR x"
        assert bl[0] < br[0], f"Case {c['id']}: BL x must be < BR x"
        assert tl[1] < bl[1], f"Case {c['id']}: TL y must be < BL y"
        assert tr[1] < br[1], f"Case {c['id']}: TR y must be < BR y"
    print(f"    [OK] {len(cases)} canonical golden test cases verified.")


def test_syntax_simulation(rules_data):
    print("\n--> Running deterministic homoglyph syntax correction simulation...")
    to_digit = rules_data["homoglyph_maps"]["to_digit"]
    to_letter = rules_data["homoglyph_maps"]["to_letter"]

    def correct_string(raw: str, template: str) -> str:
        if len(raw) != len(template):
            return raw
        out = []
        for ch, expected_type in zip(raw, template):
            if expected_type == "D":
                out.append(to_digit.get(ch, ch))
            elif expected_type == "L":
                out.append(to_letter.get(ch, ch))
            else:
                out.append(ch)
        return "".join(out)

    # Test cases: raw OCR prediction with homoglyph errors vs expected corrected string
    test_cases = [
        # France: raw "A8123CD" -> slot 1 '8' is Letter -> should become 'B'
        ("A8123CD", "LLDDDLL", "AB123CD"),
        # France: raw "ABIO3CD" -> slot 2 'I' is Digit -> '1', slot 3 'O' is Digit -> '0'
        ("ABIO3CD", "LLDDDLL", "AB103CD"),
        # Algeria: raw "01489Z12416" (11 slots, all D) -> 'Z' should become '2'
        ("01489Z12416", "DDDDDDDDDDD", "01489212416"),
        # Poland: raw "P012345" -> slot 1 '0' is Letter -> should become 'O' -> "PO12345"
        ("P012345", "LLDDDDD", "PO12345")
    ]

    for raw, tmpl, expected in test_cases:
        corrected = correct_string(raw, tmpl)
        assert corrected == expected, f"Failed homoglyph test: raw '{raw}' with tmpl '{tmpl}' got '{corrected}', expected '{expected}'"
        print(f"    [PASS] Raw: {raw:12} + Template: {tmpl:11} -> Corrected: {corrected}")


if __name__ == "__main__":
    try:
        rules = validate_regional_rules()
        validate_alphabets()
        validate_golden_manifest()
        test_syntax_simulation(rules)
        print("\n=======================================================")
        print(" [SUCCESS] All Phase 1 specifications validated 100%! ")
        print("=======================================================")
    except Exception as e:
        print(f"\n[ERROR] Validation failed: {e}", file=sys.stderr)
        sys.exit(1)
