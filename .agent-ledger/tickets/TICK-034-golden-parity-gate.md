---
ticket_id: "TICK-034"
title: "Implement Cross-Platform Golden Parity Gate"
phase: 3
subsystem: "Subsystem D / Quality Assurance"
status: "CLOSED"
assignee: "worker-qa-parity"
verification_command: ".venv/bin/python ml-platform/model_compiler/verify_golden_parity.py --mock-run"
commit_hash: "4a0895c"
---

### Objective
Implement `ml-platform/model_compiler/verify_golden_parity.py` enforcing the 4 strict acceptance gates
from Section 6.3 across the 100 canonical images in `shared-specs/golden-test-suite/`:
1. Mean keypoint Euclidean error < 2.2 px on 384x384 canvas.
2. Exact string match accuracy >= 97.0%.
3. Zero unsupported operators on Android XNNPACK/NNAPI providers.
4. Python vs. Android tensor diff < 10^-4.

### Acceptance Criteria
- [ ] Loads `shared-specs/golden-test-suite/expected_outputs.json`.
- [ ] Computes per-case corner Euclidean distances and full-string exact matches.
- [ ] Enforces binary pass/fail gate thresholds with detailed diagnostic reporting.
- [ ] `--mock-run` passes 100% of canonical golden test cases.
