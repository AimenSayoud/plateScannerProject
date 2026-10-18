---
ticket_id: "TICK-023"
title: "Implement Teacher-Student SAM 2 Auto-Labeler with Clockwise Sorting"
phase: 2
subsystem: "Subsystem A"
status: "CLOSED"
assignee: "worker-ml-data-eng"
verification_command: .venv/bin/python ml-platform/data_engineering/test_auto_labeler.py
commit_hash: "83650aa"
---

### Objective
Implement the automated 4-corner keypoint annotation pipeline (`data_engineering/auto_label_4corners_teacher.py`)
that takes standard 2-point bounding boxes, expands margins by +15%, extracts high-accuracy plate masks,
fits 4 corner vertices, and guarantees strict clockwise sorting:
- TL: argmin(x + y)
- BR: argmax(x + y)
- TR: argmin(y - x)
- BL: argmax(y - x)
Includes confidence gating (IoU >= 0.92 for auto-commit, < 0.92 for human QA).

### Acceptance Criteria
- [ ] Bounding box expansion logic (+15%).
- [ ] Polygon approximation reducing contour to exactly 4 vertices.
- [ ] Mathematical clockwise sorting implementation (`TL, TR, BR, BL`).
- [ ] `test_auto_labeler.py` test suite verifying sorting invariants and IoU calculation.
