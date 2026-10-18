---
ticket_id: "TICK-041"
title: "Configure Android Client Project & Core Engine Gradle Module"
phase: 4
subsystem: "Subsystem F"
status: "CLOSED"
assignee: "worker-android-gradle"
verification_command: ".venv/bin/python android-client/test_project_structure.py"
commit_hash: "66172b3"
---

### Objective
Initialize the Android multi-module workspace:
- `settings.gradle.kts`: Declares `:core-alpr-engine` and repositories (Google, Maven Central).
- `build.gradle.kts`: Root Gradle build with Android library and Kotlin plugins.
- `gradle/libs.versions.toml`: Centralized version catalog.
- `core-alpr-engine/build.gradle.kts`: Configured with `minSdk = 26`, `compileSdk = 35`, NDK `abiFilters += ["arm64-v8a"]`, `noCompress += ["onnx", "ort"]`, and dependencies (ONNX Runtime Mobile 1.20.0, OpenCV 4.10.0, Coroutines).

### Acceptance Criteria
- [ ] Gradle build scripts created and syntactically valid.
- [ ] Version catalog defines exact dependencies from architectural report.
- [ ] Verification script confirms module definitions and configuration.
