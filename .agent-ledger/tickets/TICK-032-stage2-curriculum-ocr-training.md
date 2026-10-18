---
ticket_id: "TICK-032"
title: "Implement Stage 2 Two-Phase Curriculum Sequence OCR Trainer"
phase: 3
subsystem: "Subsystem C"
status: "CLOSED"
assignee: "worker-ml-ocr"
verification_command: ".venv/bin/python ml-platform/training/test_ocr_pipeline.py"
commit_hash: "e0776db"
---

### Objective
Implement the CCT-XS OCR architecture config (`ml-platform/training/configs/cct_xs_v2_global.yaml`)
and the Two-Phase Curriculum OCR training pipeline (`ml-platform/training/train_ocr.py`) with:
- Phase 1: Synthetic pretraining (Epochs 1-50, LR 1e-3, AdamW + Cosine Annealing).
- Phase 2: Real-world adaptation (Epochs 51-80, LR 1e-4, 80% real / 20% hard synthetic, Label Smoothing epsilon=0.05).

### Acceptance Criteria
- [ ] `cct_xs_v2_global.yaml`: Configures 37-character alphabet, 9 slots, 160x64 input.
- [ ] `train_ocr.py`: Implements two-phase curriculum logic, label smoothing cross-entropy, and model architecture.
- [ ] `test_ocr_pipeline.py`: Forward-pass test verifying output tensor shape [1, 9, 37] and probability calibration.
