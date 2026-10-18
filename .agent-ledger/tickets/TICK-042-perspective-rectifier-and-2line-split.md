---
ticket_id: "TICK-042"
title: "Implement Perspective Rectification & 2-Line Splitter in Kotlin"
phase: 4
subsystem: "Subsystem F"
status: "CLOSED"
assignee: "worker-android-cv"
verification_command: ".venv/bin/python android-client/core-alpr-engine/test_rectifier_logic.py"
commit_hash: "725fbf6"
---

### Objective
Implement `PlatePerspectiveRectifier.kt` inside `:core-alpr-engine`:
- Measures physical aspect ratio $W/H$ from 4 clockwise corners.
- Aspect ratio >= 2.2 -> unwarps single-line plate directly to 160x64.
- Aspect ratio < 2.2 -> unwarps stacked plate to 160x120 and splits into top (0..56) and bottom (52..120) crops resized to 160x64.
- Proper native `Mat` lifecycle management to prevent memory leaks.

### Acceptance Criteria
- [ ] Aspect ratio thresholding math (2.2).
- [ ] Homography calculation using OpenCV `getPerspectiveTransform` and `warpPerspective`.
- [ ] Split line coordinates for 2-line plates.
- [ ] Logic verification harness passes.
