# Architecture

How plateScanner turns a camera frame or a photo into a validated Algerian plate number, and how
the Python and Kotlin halves are kept identical.

## 1. The big picture

```
                 ┌──────────────────────── shared-specs/ ────────────────────────┐
                 │ regional_syntax_rules.json (+ schema)   conformance/          │
                 │ golden-test-suite/ (images, expected.json, gates.json)        │
                 └───────────────┬───────────────────────────────┬───────────────┘
                                 │ read by both                  │
        ml-platform (Python)     ▼                               ▼    android-client (Kotlin)
  raw data → packs → Colab training → register ──► artifacts/models/ ──► APK assets (Gradle sync)
        │                                     manifest.json + 2 ONNX        │
        └─ alpr_ml reference pipeline  ◄──── parity (same outputs) ────►  core-alpr-engine
```

- **`shared-specs/`** holds everything both languages must agree on. Neither side keeps its own copy.
- **`ml-platform/`** builds datasets, trains models and evaluates them. It also contains a Python
  *reference pipeline* (`alpr_ml/pipeline.py`) that implements exactly what the app does.
- **`android-client/`** runs the same pipeline on device. `core-alpr-engine` is UI-free, so it runs
  on the JVM in unit tests against the real models.
- **`artifacts/models/manifest.json`** is the only description of the shipped models: file names,
  SHA-256, sizes, tensor contracts, licence, quality label and evaluation. Gradle copies the
  manifest and the files it names into the APK. The app refuses any file whose hash differs.

## 2. Recognition pipeline

Same steps in Python (`alpr_ml`) and Kotlin (`core-alpr-engine`):

| # | Step | Kotlin | Python | Details |
| --- | --- | --- | --- | --- |
| 1 | Frame → upright RGB, reticle crop | `feature-scanner/camera/PlateFrameAnalyzer` | — | CameraX RGBA_8888, row-stride aware, sensor rotation applied, buffers reused |
| 2 | Letterbox | `engine/preprocess/Letterbox`, `TensorPacker` | `preprocess.letterbox`, `to_nchw_float` | 384×384, pad value 114, float32 NCHW 0-1 |
| 3 | Detect | `engine/detector/YoloPosePlateDetector` | `pipeline.Detector` | YOLO11n-pose, NMS inside the graph; output `[1, 300, 18]` = box, score, class, 4 corners × (x, y, visibility). Best row above the threshold (0.45) |
| 4 | Rectify | `engine/rectifier/PlatePerspectiveRectifier` | `preprocess.rectify` | Homography of the 4 corners (TL, TR, BR, BL) to the OCR input size; two-line plates stay whole |
| 5 | Read | `engine/ocr/OnnxPlateOcrRecognizer`, `PlateOcrDecoders` | `pipeline.Recognizer`, `decode_fixed_slot` | uint8 NHWC RGB 64×192 → 12 slots × 11 classes (`0-9`, pad `_`); argmax per slot, pad removed; per-character confidence kept |
| 6 | Vote (live only) | `engine/consensus/TemporalPlateTracker` | — | Window of 5 frames, needs ≥ 3 agreeing frames and mean confidence ≥ 0.78; frames older than 1.2 s dropped; restarts when the box IoU with the previous frame is < 0.3 |
| 7 | Validate | `engine/consensus/RegionalSyntaxValidator` | `syntax.PlateSyntax` | Rules from `shared-specs`; fewest homoglyph corrections wins; unknown region fails closed |

`AlprPipelineCoordinator` chains the steps:

- `processFrame(...)` is the live path: detect, read, vote, validate, lock.
- `analyzeStill(...)` is the photo path: one image, no voting.
- `readWithCorners(...)` is label mode: the user supplies the corners and the detector is skipped.

`AlprEngineFactory` builds the engine from model bytes, contracts and rules. Native memory never
escapes the engine: results carry plain values and JPEG bytes.

### Algerian plate rules (`shared-specs/regional_syntax_rules.json`, region `DZ`)

- **Format:** 10 or 11 digits, `SSSSS(S) C YY WW`. That is a serial of 5 or 6 digits, a vehicle
  class of 1-9, a 2-digit model year, and a 2-digit wilaya.
- **Checks:** the wilaya must be 01-69 (codes 59-69 come into use in January 2027) and the class
  digit must be 1-9.
- **Regex:** `^[0-9]{5,6}[1-9][0-9]{2}[0-9]{2}$`
- **Printing:** groups are separated by spaces or hyphens. These are stripped before validation.
  Front plates are white and rear plates yellow.

The file still contains 7 other regions (PL, FR, IT, DE, UK, ES, US). They are used for synthetic
data and kept for a later multi-country build. The app enables only DZ (`AppModule.provideSupportedRegions`).

## 3. Model contracts

Contracts are derived from the ONNX graph when a model is registered, never written by hand, and
stored in the manifest. Both sides build their pre- and post-processing from them.

| Model | File | Input | Output | Size |
| --- | --- | --- | --- | --- |
| Detector | `plate_detector_dz.onnx` (FP32) | `images` float32 `[1, 3, 384, 384]` | `output0` `[1, 300, 18]`, 4 keypoints | 10.9 MB |
| OCR | `plate_ocr_dz_int8.onnx` (dynamic INT8) | `input` uint8 `[N, 64, 192, 3]` RGB | `plate` `[N, 12, 11]` probabilities | 1.0 MB |

**Why the detector ships as FP32:**
- An FP16 version is just as accurate (corner error 2.84% vs 2.84% of plate width).
- But one FP16 rounding step moves a corner by 0.10 px.
- The Kotlin parity tolerance is 0.01 px. It was sized to catch a real bug class: a 1/255 vs 1/256
  scaling mistake also produces 0.10 px.
- Keeping that guard was worth the extra 5.4 MB. FP16 can be rebuilt in seconds
  (`quantize_mixed_precision.quantize_detector_fp16`) if on-device speed ever favours it.

**OCR INT8 rule:** the compact model ships only if it loses ≤ 0.5 points of exact match on the
real test crops (`training/register_ocr_model.py`). The current model loses 0.46.

## 4. Keeping Python and Kotlin identical

| Check | What it proves | Where |
| --- | --- | --- |
| **Conformance vectors** | 63 plate strings with expected validation results, run by pytest and by Kotlin JUnit | `shared-specs/conformance/syntax_cases.json`; `alpr_ml/tests/test_syntax.py`, `RegionalSyntaxValidatorTest` |
| **Golden suite** | 24 synthetic DZ scenes with exact corners. Python records detector corners and OCR probabilities. Kotlin must match within 0.01 px and 1e-4; measured 1.2e-4 px and 5e-7 | `model_compiler/build_golden_suite.py`, `GoldenParityTest`, `StillAnalysisTest` |
| **Golden freshness** | Golden suite SHA-256 must equal the manifest's models; a stale suite fails the Kotlin test | `GoldenParityTest.loadModels` |
| **Manifest integrity** | Files match their SHA-256 (Python `--check`, Android `ModelAssetManager` at load time) | `build_model_manifest.py`, `core-model-manager` |
| **Spec validity** | Schema v4, every region regex agrees with 9,200 generated plates | `shared-specs/validate_specs.py` |

JVM tests use the same ONNX Runtime version as Python (1.23.2) and OpenCV 4.9.0 (openpnp). The
APK uses ONNX Runtime Android 1.31.0 and OpenCV 4.14.0; on-device numbers are not parity-tested.

## 5. Quality gates

`scripts/verify_production_readiness.py` runs every gate and lists the decisions only the owner
can make. Today 7 of 8 gates pass.

| Gate | Threshold | Today |
| --- | --- | --- |
| SPECS, PY-TESTS, MODELS (checksums), PARITY | must pass | pass |
| ACCURACY (golden, synthetic DZ) | detection ≥ 97%, mean corner error ≤ 2.2 px, exact ≥ 97% (`gates.json`) | **fail**: detection 100%, exact 24/24, corner error **2.72 px** |
| ANDROID-LINT (warnings as errors), ANDROID-TESTS, ANDROID-BUILD | must pass | pass |

The accuracy gate is still measured on synthetic scenes. The plan is to add a real-image part
once the Kaggle labels exist (plan step 4.2).

## 6. Design decisions worth knowing

- **Corners, not boxes.** The detector predicts the 4 plate corners, so a tilted plate can be
  rectified before OCR. On angled plates a skewed outline is now the main error source.
- **Real labels with unknown corners.** Most real datasets give boxes only.
  `alpr_ml/corner_refine.py` fits a quad inside each box (colour mask plus quad fit) and keeps it
  only when the fit is trustworthy. The other boxes train with corner visibility 0: the box still
  teaches detection, and the uncertain corners teach nothing.
- **Digits-only OCR.** Algerian plates have no letters. 11 classes need less data than 37, and 12
  slots cover 6-digit serials, which the old 10-slot global model could not read at all.
- **Independent test set.** The Kaggle Blida photos (different camera, city and photographer) are
  never trained on. LPA and Roboflow are split by plate number, so the same car never appears in
  both train and test.
- **No network.** ONNX Runtime and media3 merge network permissions into the app. The manifest
  removes them, and CI fails if they come back.
