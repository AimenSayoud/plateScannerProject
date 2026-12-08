"""
verify_production_readiness.py
Runs every automated release gate and reports exactly which ones passed.
A release is ready only when every automated gate passes AND every owner decision
in docs/history/REMEDIATION_PLAN.md section 2 is resolved. Nothing here is simulated.
"""

import os
import subprocess
import sys
import time

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), ".."))
ML_PYTHON = os.path.join(REPO_ROOT, "ml-platform", ".venv", "bin", "python")
GRADLEW = os.path.join(REPO_ROOT, "android-client", "gradlew")

ML = os.path.join(REPO_ROOT, "ml-platform")
ANDROID = os.path.join(REPO_ROOT, "android-client")

# (id, description, command, working directory)
GATES = [
    ("SPECS", "Shared specs: schema, consistency, regex agreement",
     [ML_PYTHON, "../shared-specs/validate_specs.py"], ML),
    ("PY-TESTS", "Python tests incl. 63 shared syntax vectors and real model conversions",
     [ML_PYTHON, "-m", "pytest", "-q"], ML),
    ("MODELS", "Model files match manifest SHA-256",
     [ML_PYTHON, "model_compiler/build_model_manifest.py", "--check"], ML),
    ("PARITY", "Golden suite: Python reference reproduces stored outputs",
     [ML_PYTHON, "model_compiler/verify_golden_parity.py", "--gate", "parity"], ML),
    ("ACCURACY", "Golden suite: corner error <= 2.2 px, exact match >= 97% (plan v3 gates)",
     [ML_PYTHON, "model_compiler/verify_golden_parity.py", "--gate", "accuracy"], ML),
    ("ANDROID-LINT", "Android lint, warnings as errors",
     [GRADLEW, "lint"], ANDROID),
    ("ANDROID-TESTS", "Kotlin unit tests incl. Kotlin-vs-Python golden parity",
     [GRADLEW, "testDebugUnitTest"], ANDROID),
    ("ANDROID-BUILD", "Debug APK of all 7 modules",
     [GRADLEW, "assembleDebug"], ANDROID),
]

# Decisions only the project owner can make (docs/history/REMEDIATION_PLAN.md, section 2).
OWNER_BLOCKERS = [
    ("D1", "Detector licence route (Ultralytics AGPL-3.0: publish source / Enterprise / permissive model)"),
    ("D2", "Training data licences: LPA has no stated licence (email the authors); Roboflow CC BY 4.0 needs attribution"),
    ("D4", "Frozen real Algerian test set: Kaggle Blida labels pending (docs/ALGERIA_PLAN.md step 2.7)"),
    ("D5", "Permanent release key: a local test key exists (~/.android/keystores); back it up or replace it"),
    ("D6", "Privacy sign-off before collecting plates from the public (PRIVACY.md)"),
]


def run_gate(command, cwd):
    if not os.path.exists(command[0]):
        return False, f"missing executable: {os.path.relpath(command[0], REPO_ROOT)}"
    res = subprocess.run(command, cwd=cwd, capture_output=True, text=True)
    tail = (res.stdout + res.stderr).strip().splitlines()[-3:]
    return res.returncode == 0, " | ".join(tail)


def main():
    start = time.time()
    passed = 0
    print("=" * 80)
    print("RELEASE READINESS — automated gates")
    print("=" * 80)
    for gate_id, title, command, cwd in GATES:
        ok, detail = run_gate(command, cwd)
        passed += ok
        print(f"[{'PASS' if ok else 'FAIL'}] {gate_id:<14} {title}")
        if not ok:
            print(f"       {detail[:300]}")

    print("\nOwner decisions (cannot be automated):")
    for blocker_id, title in OWNER_BLOCKERS:
        print(f"[OPEN] {blocker_id:<14} {title}")

    ready = passed == len(GATES) and not OWNER_BLOCKERS
    print("\n" + "=" * 80)
    print(f"Automated gates passed: {passed}/{len(GATES)} | Owner decisions open: {len(OWNER_BLOCKERS)}")
    print(f"Release ready: {'YES' if ready else 'NO'}   ({time.time() - start:.1f}s)")
    print("=" * 80)
    sys.exit(0 if passed == len(GATES) else 1)


if __name__ == "__main__":
    main()
