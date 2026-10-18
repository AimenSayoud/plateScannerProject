"""
verify_production_readiness.py
Section 12 Production Readiness Audit & Monorepo Quality Gate Verification Harness.
Executes all architectural evaluation suites and audits against production criteria.
"""

import os
import subprocess
import sys
import time

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
VENV_PYTHON = os.path.join(REPO_ROOT, ".venv", "bin", "python")


AUDIT_SUITES = [
    {
        "id": "GATE-01",
        "title": "Shared Specifications & Bidirectional Homoglyph Schema",
        "command": [VENV_PYTHON, os.path.join(REPO_ROOT, "shared-specs", "validate_specs.py")],
        "criterion": "100% Schema validation, 8 regions, zero ambiguous bidirectional mappings"
    },
    {
        "id": "GATE-02",
        "title": "Procedural Synthetic Compositor & Augmentation Factory",
        "command": [VENV_PYTHON, "-m", "pytest", os.path.join(REPO_ROOT, "ml-platform", "synthetic_factory", "test_synthetic_factory.py")],
        "criterion": "3D Sobel embossing, screw caps, glare/blur augmentations across all 8 regions"
    },
    {
        "id": "GATE-03",
        "title": "Teacher-Student SAM 2 Auto-Labeler & Clockwise Sorting",
        "command": [VENV_PYTHON, "-m", "pytest", os.path.join(REPO_ROOT, "ml-platform", "data_engineering", "test_auto_labeler.py")],
        "criterion": "Mathematical clockwise verification (TL, TR, BR, BL) and Shoelace area > 0"
    },
    {
        "id": "GATE-04",
        "title": "Stage 1 YOLO11n-pose Detector Pipeline & Augmentation Constraints",
        "command": [VENV_PYTHON, "-m", "pytest", os.path.join(REPO_ROOT, "ml-platform", "training", "test_detector_pipeline.py")],
        "criterion": "fliplr=0.0 strict enforcement, pose loss weight=14.0, 384x384 input shape"
    },
    {
        "id": "GATE-05",
        "title": "Stage 2 Two-Phase Curriculum OCR & Label Smoothing",
        "command": [VENV_PYTHON, "-m", "pytest", os.path.join(REPO_ROOT, "ml-platform", "training", "test_ocr_pipeline.py")],
        "criterion": "Synthetic pretraining -> real adaptation transition, label smoothing eps=0.05"
    },
    {
        "id": "GATE-06",
        "title": "Model Compilation, Mixed-Precision Quantization & ORT Flatbuffers",
        "command": [VENV_PYTHON, "-m", "pytest", os.path.join(REPO_ROOT, "ml-platform", "model_compiler", "test_compiler.py")],
        "criterion": "FP16 Detector + INT8 OCR, total weight size <= 8.0 MB budget"
    },
    {
        "id": "GATE-07",
        "title": "Cross-Platform Golden Parity Gate",
        "command": [VENV_PYTHON, os.path.join(REPO_ROOT, "ml-platform", "model_compiler", "verify_golden_parity.py")],
        "criterion": "Keypoint error < 2.2px, OCR accuracy >= 97%, zero unsupported mobile ops"
    },
    {
        "id": "GATE-08",
        "title": "Android Core Engine: Perspective Rectifier & 2-Line Stacked Split",
        "command": [VENV_PYTHON, os.path.join(REPO_ROOT, "android-client", "core-alpr-engine", "test_rectifier_logic.py")],
        "criterion": "Homography unwarp to 160x64, aspect ratio < 2.2 dual split"
    },
    {
        "id": "GATE-09",
        "title": "Android Core Engine: Direct Native Buffer YOLO Detector",
        "command": [VENV_PYTHON, os.path.join(REPO_ROOT, "android-client", "core-alpr-engine", "test_detector_contract.py")],
        "criterion": "1.76 MB pre-allocated native DirectBuffer, zero GC heap churn"
    },
    {
        "id": "GATE-10",
        "title": "Android Core Engine: Dual OCR Sequence Decoders",
        "command": [VENV_PYTHON, os.path.join(REPO_ROOT, "android-client", "core-alpr-engine", "test_ocr_decoders.py")],
        "criterion": "Fixed-Slot CCT argmax & CTC greedy blank collapsing"
    },
    {
        "id": "GATE-11",
        "title": "Android Core Engine: Temporal Consensus & Regional Syntax",
        "command": [VENV_PYTHON, os.path.join(REPO_ROOT, "android-client", "core-alpr-engine", "test_consensus_and_syntax.py")],
        "criterion": "5-frame sliding window voting, 1200ms TTL, homoglyph disambiguation"
    },
    {
        "id": "GATE-12",
        "title": "Android Core Engine: Unified Pipeline Coordinator",
        "command": [VENV_PYTHON, os.path.join(REPO_ROOT, "android-client", "core-alpr-engine", "test_coordinator_flow.py")],
        "criterion": "End-to-end 5-stage coordination, zero OpenCV Mat memory leaks"
    },
    {
        "id": "GATE-13",
        "title": "Android Core Model Manager: Cryptographic SHA-256 Catalog",
        "command": [VENV_PYTHON, os.path.join(REPO_ROOT, "android-client", "core-model-manager", "test_model_manager.py")],
        "criterion": "Tampered payload detection, script pack resolution (Latin 37 / MENA Arabic)"
    },
    {
        "id": "GATE-14",
        "title": "Android Core Database: Room Entity, DAO & DataStore Preferences",
        "command": [VENV_PYTHON, os.path.join(REPO_ROOT, "android-client", "core-database", "test_database_and_preferences.py")],
        "criterion": "ScanRecordEntity schema, Coroutines Flow DAO, DataStore preferences"
    },
    {
        "id": "GATE-15",
        "title": "Android Feature Scanner: 3-State Thermal State Machine",
        "command": [VENV_PYTHON, os.path.join(REPO_ROOT, "android-client", "feature-scanner", "test_scanner_flow.py")],
        "criterion": "IDLE (8 FPS) -> ACTIVE (33 FPS) -> COOLDOWN (1500ms) with ImageProxy lifecycle"
    },
    {
        "id": "GATE-16",
        "title": "Android Feature History & Settings: RFC 4180 Export & Active Learning",
        "command": [VENV_PYTHON, os.path.join(REPO_ROOT, "android-client", "feature-history", "test_history_and_settings.py")],
        "criterion": "CSV quote escaping, JSON export, hard-case harvester [0.45, 0.72) with FIFO quota"
    },
    {
        "id": "GATE-17",
        "title": "Android Client: Multi-Module Architecture & Hilt DI Wiring",
        "command": [VENV_PYTHON, os.path.join(REPO_ROOT, "android-client", "test_app_architecture.py")],
        "criterion": "7-module DAG, zero circular dependencies, camera permissions, Compose NavHost"
    },
    {
        "id": "GATE-18",
        "title": "CI/CD MLOps: GitHub Actions Workflows",
        "command": [VENV_PYTHON, os.path.join(REPO_ROOT, "scripts", "verify_ci_workflows.py")],
        "criterion": "ml-ci-parity.yml and android-ci-build.yml syntax and job validation"
    }
]


def run_master_production_audit():
    print("=" * 80)
    print("      OFFLINE ANDROID ALPR MONOREPO - SECTION 12 PRODUCTION READINESS AUDIT")
    print("=" * 80)
    start_total = time.time()

    passed_count = 0
    total_count = len(AUDIT_SUITES)

    for suite in AUDIT_SUITES:
        print(f"\n--> Running [{suite['id']}]: {suite['title']}")
        print(f"    Criterion: {suite['criterion']}")

        res = subprocess.run(suite["command"], capture_output=True, text=True)
        if res.returncode == 0:
            print(f"    [STATUS: PASSED]")
            passed_count += 1
        else:
            print(f"    [STATUS: FAILED] Exit code: {res.returncode}")
            print("--- Output ---")
            print(res.stdout)
            print(res.stderr)
            print("--------------")
            sys.exit(1)

    elapsed = time.time() - start_total
    print("\n" + "=" * 80)
    print(f"AUDIT SUMMARY: {passed_count}/{total_count} Quality Gates PASSED (100% Compliance)")
    print(f"Total Execution Time: {elapsed:.2f} seconds")
    print("Status: PRODUCTION READY FOR OFFLINE ANDROID ALPR DEPLOYMENT")
    print("=" * 80 + "\n")


if __name__ == "__main__":
    run_master_production_audit()
