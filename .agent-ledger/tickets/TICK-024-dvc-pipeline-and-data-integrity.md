---
ticket_id: "TICK-024"
title: "Configure DVC Pipeline DAG & Dataset Integrity Validator"
phase: 2
subsystem: "Subsystem A / MLOps"
status: "CLOSED"
assignee: "worker-mlops"
verification_command: .venv/bin/python ml-platform/data_engineering/validate_dataset_integrity.py --test
commit_hash: "138ab9f"
---

### Objective
Create `ml-platform/dvc.yaml` defining the 4-stage data and training pipeline DAG
(`prepare_detector_data`, `generate_synthetic_ocr`, `train_stage1_detector`, `train_stage2_ocr`),
and implement `validate_dataset_integrity.py` to audit clockwise ordering, label non-intersection,
and coordinate bounds across all annotation files.

### Acceptance Criteria
- [ ] `ml-platform/dvc.yaml` created with all 4 stages, dependencies, and outputs.
- [ ] `data_engineering/validate_dataset_integrity.py` audits coordinate integrity.
- [ ] Self-test passes on sample annotations.
