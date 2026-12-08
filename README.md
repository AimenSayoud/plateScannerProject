# plateScanner

[![CI](https://github.com/AimenSayoud/plateScannerProject/actions/workflows/ci.yml/badge.svg)](https://github.com/AimenSayoud/plateScannerProject/actions/workflows/ci.yml)
[![Interactive Showcase](https://img.shields.io/badge/Live-Interactive%20Showcase-d97706.svg)](https://aimensayoud.github.io/plateScannerProject/)
[![Licence: MIT (code)](https://img.shields.io/badge/Licence-MIT%20(code)-blue.svg)](LICENSE)
[![Android: 100% Offline](https://img.shields.io/badge/Android-100%25%20Offline-brightgreen.svg)](PRIVACY.md)

> **Interactive Project Website:** [aimensayoud.github.io/plateScannerProject](https://aimensayoud.github.io/plateScannerProject/) — test the Algerian plate Schema v4 validator, homoglyph auto-corrector, and system architecture directly in your browser.

> **Public source release note:** Trained `.onnx` model weights and raw third-party photos are intentionally withheld from this public repository pending LPA dataset licence confirmation and AGPL-3.0 detector review (see [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md)). All source code, synthetic golden scenes, contracts, evaluation JSONs, and CI test suites are included.

Offline Android app that reads **Algerian licence plates** from the live camera and from photos.
Everything runs on the phone: a 4-corner plate detector, perspective rectification, a digits-only
OCR model trained on Algerian plates, multi-frame voting and the Algerian plate rules. The app has
no internet permission.

> **Status (2026-10-24): working prototype, private testing only.**
> Models are `candidate` quality and trained partly on data whose licence is not yet confirmed (LPA),
> with an AGPL-3.0 detector, so the app must not be shared yet (see [Licences](#licences)).
> The independent real test (Kaggle Blida photos) is waiting for human labels: [docs/ALGERIA_PLAN.md](docs/ALGERIA_PLAN.md) step 2.7.

## Results so far

| Measure | Before this work | Now |
| --- | --- | --- |
| OCR exact match, 219 real Algerian crops never trained on | 35.5% (11-digit plates 0/62) | **95.0%** (11-digit 60/62) |
| Plate found, 236 real LPA photos never trained on | 22% | **97.9%** |
| Corner error on those photos (mean, % of plate width) | 7.3% | **2.8%** |
| Full pipeline on Kaggle Blida photos (by eye, samples of 24) | 1/40 | **~19/24**; exact score pending labels |
| Phone test (signed release APK) | — | first 5 real plates read correctly |
| Kotlin vs Python on the 24 golden images | — | corners within 0.00012 px, OCR probabilities within 5e-7 |

Weak spot: angled plates, where the detected outline is skewed and a digit is lost.

## Documentation

| Document | Contents |
| --- | --- |
| [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) | How the system fits together: shared specs, the recognition pipeline, model contracts, Python/Kotlin parity, quality gates |
| [docs/ANDROID_APP.md](docs/ANDROID_APP.md) | The app: modules, screens, live scanning, photo and label mode, storage and privacy, build, signing, install |
| [docs/ML_PIPELINE.md](docs/ML_PIPELINE.md) | Data sources, training packs, Colab training, model registration, evaluation, results, how to retrain |
| [docs/ALGERIA_PLAN.md](docs/ALGERIA_PLAN.md) | Roadmap, targets, what is pending (including your tasks) and the dated progress log |
| [tools/label_studio/README.md](tools/label_studio/README.md) | Correcting labels on the desktop |
| [PRIVACY.md](PRIVACY.md) · [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md) | What the app stores; licences of models, code and datasets |
| [docs/history/](docs/history/) | Original architecture reports (v2, v3) and the remediation plan that rebuilt the first scaffold |

## Repository layout

| Path | What it is |
| --- | --- |
| `shared-specs/` | Single source of truth read by Python and Kotlin: plate rules (schema v4), conformance vectors, golden parity suite and its gates |
| `ml-platform/alpr_ml/` | Python reference implementation: plate rules, geometry, preprocessing, the reference pipeline, corner refinement, synthetic plates and scenes |
| `ml-platform/data_engineering/` | Turning raw datasets into training packs; Label Studio round trip; importing samples saved in the app |
| `ml-platform/training/` | Model registration and evaluation; bootstrap detector training on synthetic scenes |
| `ml-platform/jobs/` | Scripts that run on a Colab T4 GPU, and the local driver that runs them unattended |
| `ml-platform/model_compiler/` | Quantisation, model manifest, golden suite builder, parity and accuracy gates |
| `ml-platform/artifacts/models/` | Shipped models + `manifest.json` (SHA-256, tensor contracts, licence, quality, evaluation) |
| `android-client/` | 7-module app: `core-alpr-engine` (UI-free SDK), `core-model-manager`, `core-database`, `feature-scanner`, `feature-history`, `feature-settings`, `app` |
| `tools/label_studio/` | Label Studio template and instructions |
| `scripts/verify_production_readiness.py` | Runs every gate and prints an honest release verdict |

Not in git (see `.gitignore`): `ml-platform/raw_data/` (plate photos: personal data), `ml-platform/datasets/`
(built packs), `ml-platform/artifacts/runs/` (training outputs), virtual environments, signing keys.

## Quick start

```bash
# Python 3.12 (onnxruntime 1.23.2 / torch 2.2.2 are the last Intel-Mac builds; pinned everywhere)
cd ml-platform
python3.12 -m venv .venv
.venv/bin/pip install -r requirements/train.txt      # requirements/core.txt is enough without training

# Android (JDK 17, Android SDK platform 37)
cd android-client
./gradlew assembleDebug                               # app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease                             # signed if keystore.properties exists (docs/ANDROID_APP.md)
```

## Everyday checks

```bash
ml-platform/.venv/bin/python shared-specs/validate_specs.py              # plate rules + schema
(cd ml-platform && .venv/bin/python -m pytest -q)                        # 83 Python tests
ml-platform/.venv/bin/python ml-platform/model_compiler/build_model_manifest.py --check
ml-platform/.venv/bin/python ml-platform/model_compiler/verify_golden_parity.py --gate all
(cd android-client && ./gradlew lint testDebugUnitTest assembleDebug)    # 45 JVM tests incl. Kotlin-vs-Python parity
python3 scripts/verify_production_readiness.py                           # all gates + owner decisions
```

## Licences

- **Detector:** trained with Ultralytics YOLO11n-pose, AGPL-3.0. Sharing the app needs the source
  published under AGPL, an Enterprise licence, or a permissive detector retrained on the same labels.
- **LPA dataset:** no stated licence, so private testing only until the authors answer (email
  draft in the plan, appendix A).
- **Roboflow algeria-france:** CC BY 4.0, which requires attribution.

Details: [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md). Privacy: [PRIVACY.md](PRIVACY.md).
