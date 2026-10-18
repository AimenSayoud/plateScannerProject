---
ticket_id: "TICK-022"
title: "Implement Procedural Synthetic Plate Compositor with Stage 3 Jitter"
phase: 2
subsystem: "Subsystem B"
status: "CLOSED"
assignee: "worker-cv-synthetic"
verification_command: .venv/bin/python ml-platform/synthetic_factory/test_synthetic_factory.py
commit_hash: "f2bff89"
---

### Objective
Build the procedural synthetic plate compositor (`synthetic_factory/renderer.py` and `augmentor.py`)
that dynamically samples country configurations from `shared-specs/regional_syntax_rules.json`,
generates valid license plate strings, renders TrueType font glyphs, adds 3D directional Sobel embossing,
composites mounting screw caps and frame outlines, and applies random +-3.0px corner perturbation
to model Stage 3 unwarping jitter.

### Acceptance Criteria
- [ ] `renderer.py`: Inverts country templates and renders 160x64 cropped plates.
- [ ] Applies 3D embossing/bevel via directional Sobel convolution filter.
- [ ] Injects mounting screw caps and retroreflective background texturing.
- [ ] Applies random +-3px corner perturbation before unwarping to 160x64.
- [ ] `test_synthetic_factory.py` validates rendering across PL, FR, IT, DE, UK, DZ, ES, US.
