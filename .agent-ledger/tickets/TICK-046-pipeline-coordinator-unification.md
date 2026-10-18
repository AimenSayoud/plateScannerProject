---
ticket_id: "TICK-046"
title: "Implement Production AlprPipelineCoordinator in Kotlin"
phase: 4
subsystem: "Subsystem F"
status: "CLOSED"
assignee: "worker-android-coordinator"
verification_command: ".venv/bin/python android-client/core-alpr-engine/test_coordinator_flow.py"
commit_hash: "6646560"
---

### Objective
Implement `AlprPipelineCoordinator.kt` unifying all 5 pipeline stages inside `:core-alpr-engine`:
- Accepts raw viewfinder ROI RGB `Mat` and active region code.
- Stage 2: `YoloPosePlateDetector` detects best plate and 4 corners.
- Stage 3: `PlatePerspectiveRectifier` unwarps plate crop(s).
- Stage 4: `OnnxPlateOcrRecognizer` predicts text and per-character confidences.
- Stage 5A: `TemporalPlateTracker` votes across video window.
- Stage 5B: `RegionalSyntaxValidator` validates template and corrects homoglyphs.
- Produces verified `PlateScanResult` with zero native memory leaks.

### Acceptance Criteria
- [ ] End-to-end pipeline coordination logic implemented.
- [ ] Proper lifecycle cleanup (`AutoCloseable`, OpenCV `Mat.release()`).
- [ ] Comprehensive verification test suite passes.
