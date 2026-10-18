---
ticket_id: "TICK-031"
title: "Configure Stage 1 YOLO11n-pose Detector Training Lab"
phase: 3
subsystem: "Subsystem C"
status: "CLOSED"
assignee: "worker-ml-detector"
verification_command: ".venv/bin/python ml-platform/training/test_detector_pipeline.py"
commit_hash: "4189943"
---

### Objective
Create the Stage 1 YOLO11n-pose detector configuration (`ml-platform/training/configs/yolo11n_pose_plate.yaml`)
and training orchestration script (`ml-platform/training/train_detector.py`) enforcing clockwise corner keypoint
regression with domain-specific hyperparameters (`fliplr: 0.0`, `pose: 14.0`, `box: 7.5`, `imgsz: 384`).

### Acceptance Criteria
- [ ] `yolo11n_pose_plate.yaml`: 1 class, 4 keypoints [TL, TR, BR, BL], `fliplr: 0.0`, `pose: 14.0`.
- [ ] `train_detector.py`: Command-line training orchestrator, dataset YAML verification, hyperparameter validation.
- [ ] `test_detector_pipeline.py`: Unit test verifying YAML parser, tensor input/output shapes [1, 3, 384, 384] and [1, 17, 3024].
