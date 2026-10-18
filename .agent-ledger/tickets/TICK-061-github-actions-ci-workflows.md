---
ticket_id: "TICK-061"
title: "Configure GitHub Actions Workflows for ML Parity and Android CI"
phase: 6
subsystem: "Subsystem K"
status: "CLOSED"
assignee: "worker-ci-cd"
verification_command: ".venv/bin/python scripts/verify_ci_workflows.py"
commit_hash: "d0e7e2d"
---

### Objective
Configure robust GitHub Actions CI/CD workflows:
- `.github/workflows/ml-ci-parity.yml`: Runs shared specification validation, synthetic dataset checks, model compilation, and cross-platform golden parity gate on every PR touching `ml-platform/**` or `shared-specs/**`.
- `.github/workflows/android-ci-build.yml`: Builds all 7 Gradle modules, runs unit tests, verifies AAR SDK artifact packaging and AAB app shell assembly on PRs touching `android-client/**`.

### Acceptance Criteria
- [ ] Valid YAML syntax for both GitHub Actions workflows.
- [ ] Comprehensive pipeline steps matching monorepo structure.
- [ ] Verification script checks and validates action configs.
