---
ticket_id: "TICK-053"
title: "Implement CameraX Analyzer, 3-State Thermal Machine & Compose Reticle"
phase: 5
subsystem: "Subsystem H"
status: "CLOSED"
assignee: "worker-scanner"
verification_command: ".venv/bin/python android-client/feature-scanner/test_scanner_flow.py"
commit_hash: "52bfa5b"
---

### Objective
Implement `:feature-scanner` module:
- `AlprCameraAnalyzer.kt`: CameraX `ImageAnalysis.Analyzer` integrating with `AlprPipelineCoordinator`.
- 3-State Adaptive Frame-Rate & Thermal State Machine:
  - `IDLE_WATCH`: 8 FPS low power sampling when no plate is in reticle.
  - `ACTIVE_BURST`: 30-45 FPS continuous high-speed tracking when plate is detected.
  - `COOLDOWN_LOCK`: 1,500 ms pause after successful consensus lock to prevent battery drain.
- `ScannerOverlayReticle.kt`: Jetpack Compose custom Canvas drawing corner brackets, bounding box, and animated pulse.
- `ScannerTelemetryHud.kt`: Real-time telemetry HUD displaying FPS, inference latency, temperature state, and status badge.
- `ScannerViewModel.kt`: StateFlow coordinator binding CameraX analysis events to Compose UI.

### Acceptance Criteria
- [ ] 3-state thermal machine correctly switches rates on detection, lock, and idle timeout.
- [ ] Non-blocking CameraX image buffer lifecycle management.
- [ ] Compose reticle canvas and HUD metrics.
- [ ] Verification test suite passes.
