---
ticket_id: "TICK-051"
title: "Implement Core Model Manager with SHA-256 Checksum Validation"
phase: 5
subsystem: "Subsystem E"
status: "CLOSED"
assignee: "worker-model-manager"
verification_command: ".venv/bin/python android-client/core-model-manager/test_model_manager.py"
commit_hash: "d3364c2"
---

### Objective
Implement `:core-model-manager` module:
- `ModelAssetManager.kt`: Load ONNX/ORT model buffers from APK assets or external cache.
- `ModelChecksumCatalog.kt`: Cryptographic SHA-256 integrity validation prior to loading into ORT.
- Dynamic script pack registry: Maps country code to regional OCR model assets (Latin 37, MENA Arabic, etc.).
- Robust fallback and corrupted asset detection.

### Acceptance Criteria
- [ ] Model asset loading and direct ByteBuffer wrapping.
- [ ] SHA-256 hash calculation and catalog validation.
- [ ] Regional script pack resolver.
- [ ] Verification test suite passes.
