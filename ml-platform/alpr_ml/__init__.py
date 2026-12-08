"""Shared Python implementation of the ALPR pipeline contracts (specs, syntax, preprocessing)."""

import os

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
SPECS_DIR = os.path.join(REPO_ROOT, "shared-specs")
