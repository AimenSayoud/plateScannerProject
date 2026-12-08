import json
import os

import pytest

from alpr_ml import SPECS_DIR
from alpr_ml.syntax import PlateSyntax, normalize

CASES_PATH = os.path.join(SPECS_DIR, "conformance", "syntax_cases.json")

with open(CASES_PATH, "r", encoding="utf-8") as f:
    CASES = json.load(f)["cases"]


@pytest.fixture(scope="module")
def syntax():
    return PlateSyntax.load()


@pytest.mark.parametrize("case", CASES, ids=[f"{c['region']}-{c['input']}" for c in CASES])
def test_conformance_vector(syntax, case):
    assert syntax.validate_and_correct(case["input"], case["region"]) == case["expected"], case["note"]


def test_every_region_has_vectors(syntax):
    covered = {c["region"] for c in CASES}
    assert set(syntax.regions) <= covered


def test_exact_reading_beats_corrected_reading(syntax):
    # LLDDDDX would accept KA8123H after correcting B->8; the exact LLLDDDX reading must win.
    assert syntax.validate_and_correct("KAB123H", "DE") == "KAB123H"


def test_normalize():
    assert normalize(" ab-12.3 c ") == "AB123C"
