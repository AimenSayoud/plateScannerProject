"""
test_project_structure.py
Verification harness for Android multi-module project structure and Gradle configurations.
"""

import os
import sys

CLIENT_DIR = os.path.dirname(os.path.abspath(__file__))
SETTINGS_PATH = os.path.join(CLIENT_DIR, "settings.gradle.kts")
ROOT_BUILD_PATH = os.path.join(CLIENT_DIR, "build.gradle.kts")
TOML_PATH = os.path.join(CLIENT_DIR, "gradle", "libs.versions.toml")
ENGINE_BUILD_PATH = os.path.join(CLIENT_DIR, "core-alpr-engine", "build.gradle.kts")


def test_android_project_structure():
    print("\n--> Verifying Android Multi-Module Gradle Infrastructure...")

    # 1. Settings.gradle.kts
    assert os.path.exists(SETTINGS_PATH), "Missing settings.gradle.kts"
    with open(SETTINGS_PATH, "r", encoding="utf-8") as f:
        settings_text = f.read()
    assert 'include(":core-alpr-engine")' in settings_text
    assert 'include(":app")' in settings_text
    print("    [PASS] settings.gradle.kts defines multi-module hierarchy.")

    # 2. libs.versions.toml
    assert os.path.exists(TOML_PATH), "Missing libs.versions.toml"
    with open(TOML_PATH, "r", encoding="utf-8") as f:
        toml_text = f.read()
    assert 'onnxruntime = "1.20.0"' in toml_text
    assert 'opencv = "4.10.0"' in toml_text
    assert 'camerax = "1.4.1"' in toml_text
    assert 'room = "2.6.1"' in toml_text
    print("    [PASS] libs.versions.toml pins ONNX Runtime 1.20.0, OpenCV 4.10.0, CameraX 1.4.1.")

    # 3. core-alpr-engine/build.gradle.kts
    assert os.path.exists(ENGINE_BUILD_PATH), "Missing core-alpr-engine/build.gradle.kts"
    with open(ENGINE_BUILD_PATH, "r", encoding="utf-8") as f:
        engine_build = f.read()
    assert 'abiFilters += listOf("arm64-v8a")' in engine_build
    assert 'noCompress += listOf("onnx", "ort")' in engine_build
    assert "libs.onnxruntime.android" in engine_build
    assert "libs.opencv.android" in engine_build
    print("    [PASS] core-alpr-engine/build.gradle.kts configured with ABI filtering & noCompress.")


if __name__ == "__main__":
    test_android_project_structure()
    print("\n[SUCCESS] Android project Gradle infrastructure verified 100%!")
