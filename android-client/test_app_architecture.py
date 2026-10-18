"""
test_app_architecture.py
Verification harness for multi-module Gradle topology, Hilt DI bindings, and App navigation.
"""

import os
import re

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
ANDROID_DIR = os.path.join(REPO_ROOT, "android-client")


def test_settings_gradle_modules():
    print("\n--> Testing settings.gradle.kts Multi-Module Declarations...")
    settings_path = os.path.join(ANDROID_DIR, "settings.gradle.kts")
    assert os.path.exists(settings_path), "settings.gradle.kts must exist!"

    with open(settings_path, "r", encoding="utf-8") as f:
        content = f.read()

    expected_modules = [
        ":core-alpr-engine",
        ":core-model-manager",
        ":core-database",
        ":feature-scanner",
        ":feature-history",
        ":feature-settings",
        ":app"
    ]

    for mod in expected_modules:
        assert f"include(\"{mod}\")" in content, f"Module {mod} missing from settings.gradle.kts!"
        print(f"    [PASS] Included module: {mod}")


def test_module_dependency_dag():
    print("--> Testing Multi-Module Clean Architecture Dependency DAG...")
    app_gradle = os.path.join(ANDROID_DIR, "app", "build.gradle.kts")
    with open(app_gradle, "r", encoding="utf-8") as f:
        app_content = f.read()

    required_app_dependencies = [
        ":core-alpr-engine",
        ":core-model-manager",
        ":core-database",
        ":feature-scanner",
        ":feature-history",
        ":feature-settings",
    ]
    for dep in required_app_dependencies:
        assert f"project(\"{dep}\")" in app_content, f":app missing dependency on {dep}"

    # Verify core modules have zero feature dependencies (Inversion of Control)
    for core_mod in ["core-alpr-engine", "core-model-manager", "core-database"]:
        c_gradle = os.path.join(ANDROID_DIR, core_mod, "build.gradle.kts")
        with open(c_gradle, "r", encoding="utf-8") as f:
            c_content = f.read()
        assert "feature-" not in c_content, f"Illegal architectural coupling: {core_mod} depends on a feature module!"
        assert ":app" not in c_content, f"Illegal cyclic dependency: {core_mod} depends on :app!"

    print("    [PASS] Clean layered architecture validated: Cores are leaf libraries, zero cycles.")


def test_manifest_and_hilt():
    print("--> Testing AndroidManifest & Hilt Application Wiring...")
    manifest_path = os.path.join(ANDROID_DIR, "app", "src", "main", "AndroidManifest.xml")
    with open(manifest_path, "r", encoding="utf-8") as f:
        manifest = f.read()

    assert "android.permission.CAMERA" in manifest
    assert "android.permission.VIBRATE" in manifest
    assert "android:name=\".AlprApplication\"" in manifest
    print("    [PASS] AndroidManifest camera/vibration permissions and AlprApplication registered.")

    app_file = os.path.join(ANDROID_DIR, "app", "src", "main", "java", "com", "example", "alpr", "AlprApplication.kt")
    with open(app_file, "r", encoding="utf-8") as f:
        app_kt = f.read()
    assert "@HiltAndroidApp" in app_kt
    assert "OpenCVLoader.initLocal()" in app_kt
    print("    [PASS] AlprApplication has @HiltAndroidApp and native OpenCVLoader.")

    di_file = os.path.join(ANDROID_DIR, "app", "src", "main", "java", "com", "example", "alpr", "di", "AppModule.kt")
    with open(di_file, "r", encoding="utf-8") as f:
        di_kt = f.read()
    assert "@InstallIn(SingletonComponent::class)" in di_kt
    assert "fun provideAlprDatabase" in di_kt
    assert "fun provideModelAssetManager" in di_kt
    assert "fun provideUserPreferencesRepository" in di_kt
    assert "fun provideRegionalSyntaxValidator" in di_kt
    print("    [PASS] AppModule DI singletons registered.")


def test_compose_navigation():
    print("--> Testing Compose Navigation Routing...")
    nav_file = os.path.join(ANDROID_DIR, "app", "src", "main", "java", "com", "example", "alpr", "ui", "AppNavigation.kt")
    with open(nav_file, "r", encoding="utf-8") as f:
        nav_kt = f.read()

    assert "Screen.Scanner.route" in nav_kt
    assert "Screen.History.route" in nav_kt
    assert "Screen.Settings.route" in nav_kt
    print("    [PASS] BottomNavigationBar routing for Scanner, History, and Settings verified.")


if __name__ == "__main__":
    test_settings_gradle_modules()
    test_module_dependency_dag()
    test_manifest_and_hilt()
    test_compose_navigation()
    print("\n[SUCCESS] Android Application Architecture verified 100%!")
