"""
test_synthetic_factory.py
Automated test suite and validation harness for the Procedural Synthetic Plate Factory.
"""

import json
import os
import re
import sys

import cv2
import numpy as np
import pytest

sys.path.insert(0, os.path.dirname(__file__))
from renderer import ProceduralPlateCompositor, PlateStringGenerator
from augmentor import SyntheticPlateAugmentor

OUTPUTS_DIR = os.path.join(os.path.dirname(__file__), "sample_outputs")


def test_plate_generation_and_regex_match():
    compositor = ProceduralPlateCompositor()
    augmentor = SyntheticPlateAugmentor()
    os.makedirs(OUTPUTS_DIR, exist_ok=True)

    regions = ["PL", "FR", "IT", "DE", "UK", "DZ", "ES", "US"]
    print("\n--> Testing Synthetic Compositor across all 8 regions...")

    for code in regions:
        region_rule = compositor.string_gen.regions_map[code]
        regex_pattern = region_rule.get("regex")
        compiled_regex = re.compile(regex_pattern) if regex_pattern else None

        # Generate 5 test plates per region
        for i in range(5):
            crop, plate_str = compositor.render_and_crop(code, output_size=(160, 64), jitter_px=3.0)
            
            # Assertions on crop shape and types
            assert isinstance(crop, np.ndarray), f"Expected numpy array for {code}"
            assert crop.shape == (64, 160, 3), f"Expected shape (64, 160, 3) for {code}, got {crop.shape}"
            assert crop.dtype == np.uint8, f"Expected dtype uint8 for {code}"

            # Assert regex match
            if compiled_regex:
                assert compiled_regex.match(plate_str), (
                    f"Generated plate '{plate_str}' does not match regex '{regex_pattern}' for {code}"
                )

            # Test augmentation pipeline
            augmented_crop = augmentor.augment(crop)
            assert augmented_crop.shape == (64, 160, 3), "Augmented crop changed shape"
            assert augmented_crop.dtype == np.uint8, "Augmented crop changed dtype"

            # Save the first sample of each region
            if i == 0:
                sample_path = os.path.join(OUTPUTS_DIR, f"synth_{code.lower()}_{plate_str}.png")
                bgr = cv2.cvtColor(augmented_crop, cv2.COLOR_RGB2BGR)
                cv2.imwrite(sample_path, bgr)
                print(f"    [PASS] Region {code:<3} -> Generated: {plate_str:<12} (Saved {os.path.basename(sample_path)})")


if __name__ == "__main__":
    test_plate_generation_and_regex_match()
    print("\n[SUCCESS] Synthetic Factory passed 100% of tests!")
