# Android app

Package `com.example.alpr`, version 1.0.0. minSdk 26 (Android 8.0), targetSdk 36, compileSdk 37.
Ships `arm64-v8a` native code only, so it needs a 64-bit ARM phone. Release APK: 74.6 MB, of which
ONNX Runtime is ~33 MB, OpenCV ~24 MB and the models ~12 MB.

Toolchain: AGP 9.4.1, Gradle 9.8.2, Kotlin 2.4.21, Jetpack Compose, Hilt 2.60.1, CameraX,
Room, DataStore, ONNX Runtime Android 1.31.0, OpenCV 4.14.0.

## 1. Modules

| Module | Depends on | Responsibility |
| --- | --- | --- |
| `core-alpr-engine` | ONNX Runtime, OpenCV | UI-free recognition SDK: detector, rectifier, OCR, temporal tracker, syntax validator, `AlprPipelineCoordinator`, `AlprEngineFactory`. Runs on the JVM in tests |
| `core-model-manager` | — | `ModelAssetManager`: reads `manifest.json` from assets and rejects any model whose SHA-256 or size differs |
| `core-database` | Room, DataStore | Scan history (Room, schema exported to `schemas/`), user preferences, plate crop files, retention, active-learning hard cases, labelled samples + zip export |
| `feature-scanner` | engine, database | Live **Scanner** tab (CameraX analyzer, reticle, HUD, power state machine) and **Photo** tab (photo/gallery analysis, debug view, label mode) |
| `feature-history` | database | **History** tab: list, search, delete, CSV export (RFC 4180) |
| `feature-settings` | database | **Settings** tab: power profile, active learning, haptics, retention, delete data. The region picker is hidden while only DZ is enabled |
| `app` | all | Hilt graph (`di/AppModule.kt`), navigation (`ui/AppNavigation.kt`), asset sync from `ml-platform`, manifest permission stripping |

The Gradle task `syncSharedAssets` copies three things into the APK's assets at build time:
`shared-specs/regional_syntax_rules.json`, `ml-platform/artifacts/models/manifest.json`, and every
model file the manifest names. Change the models by rebuilding the manifest, never by copying files
into `assets/`.

## 2. Screens

### Scanner (live)
- Camera preview with a reticle. Only the reticle area is analysed.
- A frame goes through detect → rectify → read → vote. A plate **locks** when 3 of the last 5
  frames agree on it with mean confidence ≥ 0.78 and the Algerian rules accept it.
- A lock saves a scan (text, confidence, time, crop) and can vibrate.
- The HUD shows FPS, latency and the power state. A banner warns while the models are not
  `production` quality.
- **Power state machine** (`thermal/ThermalStateMachine`): idle sampling when no plate is seen,
  burst mode while one is, and a 1.5 s cooldown after a lock. The Settings profile picks the intervals:

| Profile | Idle interval | Burst interval |
| --- | --- | --- |
| HIGH_ACCURACY | 66 ms | every frame |
| BALANCED (default) | 125 ms | 30 ms |
| BATTERY_SAVER | 250 ms | 100 ms |

### Photo (single image, debug and labelling)
1. **Take photo** (camera via `TakePicture`, file in `cache/captures`) or **Gallery**.
   EXIF rotation is applied.
2. The debug panel shows the detected outline and score, the rectified crop exactly as the OCR saw
   it, the raw reading with per-digit confidence, and the validated text.
3. **Label** mode:
   - Drag the 4 corners; the crop is re-read live.
   - Type the number as printed (digits only).
   - Pick layout (1/2/3 lines) and colour, or mark *Unreadable (save corners only)*.
   - **Save sample**.
4. **Export (n)** zips every saved sample, plus the hard cases if active learning is on, and opens
   the share sheet. On the desktop, `ml-platform/data_engineering/ingest_app_samples.py` turns the
   zip into detector and OCR training records.

### History
Saved scans with crop thumbnails, search by plate, delete one, **Export CSV** (plate, region,
confidence, UTC time) via the share sheet.

### Settings
- Power profile.
- Active learning: off by default. When on, it keeps crops the reader is unsure about (45-72%
  confidence), up to 500 files.
- Haptic feedback on lock.
- Retention: 7, 30 or 90 days, or never.
- *Delete all scans* and *Delete collected images*.

## 3. Data on the device

| What | Where | Lifetime |
| --- | --- | --- |
| Scan records | Room database | Retention setting (default 30 days); purged at app start |
| Plate crops (JPEG) | `noBackupFilesDir/crops` | Deleted with their record |
| Hard cases (opt-in) | `noBackupFilesDir/hard_cases` | Until deleted; max 500, oldest first out |
| Labelled samples | `noBackupFilesDir/samples/<id>/{image.jpg, crop.jpg, label.json}` | Until the app is uninstalled |
| Camera captures | `cache/captures` (FileProvider) | Cache |

- **No network.** INTERNET and ACCESS_NETWORK_STATE, merged in by libraries, are removed in the manifest.
- **No backup.** `allowBackup=false` and the backup rules exclude everything.
- **No location.** No location permission is requested.

See [PRIVACY.md](../PRIVACY.md).

## 4. Build, sign, install

```bash
cd android-client
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk (package com.example.alpr.debug)
./gradlew assembleRelease      # app/build/outputs/apk/release/app-release.apk (R8 minified, resources shrunk)
./gradlew lint testDebugUnitTest
```

**Release signing.** `app/build.gradle.kts` reads `android-client/keystore.properties`:
`storeFile`, `storePassword`, `keyAlias`, `keyPassword`. Without that file, release builds are unsigned.

- **The current key** was made on 2026-10-24: `~/.android/keystores/platescanner-release.jks`
  (PKCS12, RSA 4096, alias `platescanner`, valid ~27 years). Its password is in `keystore.properties`.
- Both files are gitignored and outside the repo history.
- **Back both up.** Android only installs an update over an existing install if the update is
  signed with the same key.
- Certificate SHA-256: `af:91:eb:4f:78:0f:6b:ce:b1:7b:f4:53:af:39:40:c3:ea:34:ef:73:de:c8:38:d4:69:6b:0b:7f:9b:9f:23:0e`.

**Install:**
- **USB:** `adb install -r app/build/outputs/apk/release/app-release.apk`.
- **Without a cable:** copy the APK to the phone and open it, allowing "install unknown apps".

Before any public release:
- Rename the package away from `com.example.*`. This changes the app identity, so it installs as a new app.
- Settle the detector licence (AGPL) and the LPA data licence.

## 5. Tests (45 JVM tests)

| Area | Tests |
| --- | --- |
| Engine | `GoldenParityTest` (Kotlin vs Python on 24 golden images, real models), `StillAnalysisTest` (photo and label paths), `RegionalSyntaxValidatorTest` (shared conformance vectors), `TemporalPlateTrackerTest`, `PlateOcrDecodersTest`, `LetterboxTest`, `TensorPackerTest`, `PlatePerspectiveRectifierTest` |
| Model manager | `ModelAssetManagerTest` (hash and size rejection) |
| Database | `StorageTest`, `LabelledSampleStoreTest` |
| Features | `ExportHelperTest` (CSV), `ScannerGeometryTest`, `ThermalStateMachineTest` |

The engine tests read the real models from `ml-platform/artifacts/models` (system property
`alpr.modelsDir`) and the specs from `shared-specs/`.
