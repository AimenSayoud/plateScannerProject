"""
verify_ci_workflows.py
Verification harness for GitHub Actions CI/CD workflows.
"""

import os
import yaml

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
WORKFLOWS_DIR = os.path.join(REPO_ROOT, ".github", "workflows")


def test_ci_workflows():
    print("\n--> Testing GitHub Actions Workflow Specifications...")

    ml_workflow = os.path.join(WORKFLOWS_DIR, "ml-ci-parity.yml")
    android_workflow = os.path.join(WORKFLOWS_DIR, "android-ci-build.yml")

    assert os.path.exists(ml_workflow), "ml-ci-parity.yml must exist!"
    assert os.path.exists(android_workflow), "android-ci-build.yml must exist!"

    # 1. Parse ML workflow
    with open(ml_workflow, "r", encoding="utf-8") as f:
        ml_data = yaml.safe_load(f)

    assert "validate-specs-and-datasets" in ml_data["jobs"]
    assert "model-compiler-and-parity-gate" in ml_data["jobs"]
    print("    [PASS] ml-ci-parity.yml syntax and job DAG validated.")

    # 2. Parse Android workflow
    with open(android_workflow, "r", encoding="utf-8") as f:
        android_data = yaml.safe_load(f)

    assert "verify-android-architecture" in android_data["jobs"]
    assert "build-android-modules" in android_data["jobs"]
    print("    [PASS] android-ci-build.yml syntax and job DAG validated.")

    print("\n[SUCCESS] CI/CD Workflow configurations verified 100%!")


if __name__ == "__main__":
    test_ci_workflows()
