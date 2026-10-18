---
ticket_id: "TICK-043"
title: "Implement Zero-Copy Direct Native Buffer Plate Detector in Kotlin"
phase: 4
subsystem: "Subsystem F"
status: "CLOSED"
assignee: "worker-android-detector"
verification_command: ".venv/bin/python android-client/core-alpr-engine/test_detector_contract.py"
commit_hash: "8834127"
---

### Objective
Implement `YoloPosePlateDetector.kt` inside `:core-alpr-engine`:
- Pre-allocates single direct native `FloatBuffer` (1 * 3 * 384 * 384 * 4 bytes = 1.76 MB) at initialization.
- Reuses buffer on every frame (0 GC churn).
- Packs planar NCHW channels normalized to [0.0, 1.0].
- Parses embedded NMS output tensor [1, max_det, 18] and scales coordinates back to original ROI dimensions.

### Acceptance Criteria
- [ ] Direct ByteBuffer allocation and `nativeOrder()` configuration.
- [ ] Planar NCHW channel packing loop.
- [ ] Output parsing extracting score and 4 clockwise corners [TL, TR, BR, BL].
- [ ] Verification test passes.
