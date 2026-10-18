---
ticket_id: "TICK-044"
title: "Implement ONNX Sequence OCR Recognizer with Dual Decoders in Kotlin"
phase: 4
subsystem: "Subsystem F"
status: "CLOSED"
assignee: "worker-android-ocr"
verification_command: ".venv/bin/python android-client/core-alpr-engine/test_ocr_decoders.py"
commit_hash: "a101c41"
---

### Objective
Implement `OnnxPlateOcrRecognizer.kt` inside `:core-alpr-engine` with dual decoding support:
1. Fixed-Slot CCT Decoder (`decodeFastPlateOcr`): Iterates over character slots, argmax class selection, drops padding token `_`.
2. CTC Greedy Decoder (`decodeCtcGreedy`): Iterates over $T=40$ time steps, collapses repeated adjacent tokens, and skips CTC blank token (index 0).

### Acceptance Criteria
- [ ] Both decoding algorithms implemented in clean Kotlin.
- [ ] Input tensor normalization to [0.0, 1.0] or [-1.0, 1.0].
- [ ] Returns `OcrPrediction` containing text string, mean confidence, and per-character confidence array.
- [ ] Verification harness verifies decoding accuracy on test vectors.
