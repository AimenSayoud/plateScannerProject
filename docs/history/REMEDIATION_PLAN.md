# plateScanner Remediation Plan (A to Z)

Source: the 2026-10-22 audit ("plateScanner — Full Plan-to-Execution Audit").
Branch: `fix/remediation`. Status legend: `[ ]` todo · `[~]` in progress · `[x]` done and verified · `[!]` blocked on owner.

## 0. Ground rules

1. **No simulated success.** A gate either runs the real thing or fails. No `except Exception: pass`, no copying ground truth into predictions, no hard-coded metrics.
2. **Every step has a verification command.** A step is `[x]` only after that command passes on this machine. The command is recorded in the step.
3. **One source of truth.** Region rules, model contracts and model checksums are generated from files in `shared-specs/` or `ml-platform/artifacts/`, never hand-copied.
4. **Honest labels.** Models trained on CPU here are *smoke models*. They prove the pipeline end to end but are not accurate, and they are labelled that way in their manifest.

## 1. Environment facts that shape this plan

| Fact | Consequence |
| --- | --- |
| Intel Mac (i5-4278U, 8 GB, no GPU) | Real detector training at production quality needs a GPU (owner). Here: smoke-scale CPU training only. |
| Last onnxruntime wheel for macOS x86_64 is 1.23.2 (cp310–cp313) | ML platform moves to **Python 3.12** (pyenv). Python ORT is pinned to 1.23.2 on Intel Mac; Linux CI can use the latest. |
| Last PyTorch for macOS x86_64 is 2.2.2 | Training extras pin `torch==2.2.2`, `numpy<2` on Intel Mac. |
| JDK 17, Android SDK platforms 36/37, build-tools 35/36, no system images | Real Gradle builds and JVM unit tests work here. On-device instrumented tests are deferred to CI (emulator job). |
| onnxruntime-android latest 1.31.0, OpenCV Maven latest 5.0.0 / 4.14.0 | Upgrade ORT to 1.31.0 (includes the 16 KB JNI fix). OpenCV stays on the 4.x line (4.14.0) to avoid 5.0 API breaks. |

## 2. Owner decisions (cannot be made by the engineer)

| ID | Decision | Default used until decided |
| --- | --- | --- |
| D1 | Detector licence route: Ultralytics Enterprise licence, AGPL-3.0 app, or a permissive (Apache-2.0) keypoint model | Ultralytics used **for development only**; release is blocked until D1 is made (`[!]`). |
| D2 | Training data for commercial use: UFPR-ALPR and RodoSol-ALPR are academic, non-commercial | Not used. CCPD (MIT) + synthetic scenes only. |
| D3 | GPU budget for production training | Smoke training on CPU; full-run commands documented. |
| D4 | Launch regions and ≥ 1,000 licensed real test plates per region | Golden set = synthetic scenes now; real-image slots defined. |
| D5 | Release keystore and Play listing | Release build reads signing config from `keystore.properties`; never the debug key. |
| D6 | DPIA / privacy sign-off for EU field data collection | Active learning off by default and gated behind an explicit consent switch. |

## 3. Phases and steps

### Phase A — Honesty baseline

- [x] **A1** Reopen all 22 ledger tickets with the audit reason (new `reopen` command in `agent_ledger.py`). This plan is the remediation tracker. *Verify:* `python3 .agent-ledger/agent_ledger.py status` shows no CLOSED legacy tickets.
- [x] **A2** Remove fake success paths: the ground-truth copy in `verify_golden_parity.py`, the catch-all fallback in `compile_to_ort.py`, the metadata-only "quantization", the placeholder graph builder in `export_and_simplify_onnx.py`, and the "verified" prints in training scripts. *Verify:* `grep -rn "pred_corners = gt_corners\|except (ImportError, Exception)\|FP16_ARM_NEON\|make_node(\"Identity\"" ml-platform` returns nothing.
- [x] **A3** Delete the six placeholder model files. Missing models become a hard failure. *Verify:* `verify_golden_parity.py` exits non-zero with "model not found".
- [x] **A4** Rewrite `scripts/verify_production_readiness.py` to run the real gates below and print what actually passed. *Verify:* it reports FAIL for every gate not yet implemented.

### Phase B — Python toolchain

- [x] **B1** Python 3.12 venv at `ml-platform/.venv` with pinned `requirements/*.txt` (core, train, export) and a corrected `pyproject.toml` (`testpaths`, optional extras, `dvc`). *Verify:* `ml-platform/.venv/bin/python -c "import onnxruntime, onnx, cv2, albumentations"`.
- [x] **B2** One shared Python package `ml-platform/alpr_ml/` holding the spec loader, syntax validator, preprocessing and reference pipeline, so scripts stop duplicating logic. *Verify:* `pytest ml-platform` green.

### Phase C — Shared specs made correct and testable

- [x] **C1** Schema v4 for `regional_syntax_rules.json`: per-slot banned letters, forbidden substrings, `regex` enforced, `two_line_max_aspect` per region, wilaya range, explicit `ANY` region. A JSON Schema file validates it. *Verify:* `python shared-specs/validate_specs.py`.
- [x] **C2** Fix rules against sources: UK (I/Q/Z banned in the area code; I/Q banned in the random letters; Z allowed there), Poland (no Q; B/D/I/O/Z banned in the series; add DDLDD-style series), Germany (1–3 letter district, max 8 chars, E/H suffix; umlauts noted as unsupported by Latin-37), France (I/O/U, SS excluded), Algeria (5-digit serial + class + year + wilaya, codes up to 69 from Jan 2027). *Verify:* conformance vectors (C3) pass.
- [x] **C3** `shared-specs/conformance/syntax_cases.json`: ≥ 10 valid and invalid cases per region, plus homoglyph corrections. The same file is run by pytest **and** by Kotlin JUnit. *Verify:* both test suites green on the same vectors.
- [x] **C4** Gradle copies `shared-specs/regional_syntax_rules.json` into app assets at build time. The committed duplicate is removed. *Verify:* `./gradlew :app:mergeDebugAssets` output contains the file; `git ls-files android-client | grep regional_syntax` is empty.

### Phase D — Android build that really compiles

- [x] **D1** Gradle wrapper, `gradle.properties` (`android.useAndroidX=true`, JVM args), and an upgraded version catalog: AGP / Kotlin / KSP / Hilt / Compose BOM / CameraX / Room at current stable, ORT 1.31.0, OpenCV 4.14.0, compile/target SDK 36. *Verify:* `./gradlew help`.
- [x] **D2** Missing files: ProGuard/consumer rules (ORT and OpenCV keep rules), minimal `res/` (theme, launcher icon). Replace deprecated `aaptOptions`. *Verify:* `./gradlew assembleDebug` green.
- [x] **D3** Release signing from `keystore.properties` (D5), never the debug key. *Verify:* `assembleRelease` fails clearly without a keystore and is never signed with debug.
- [x] **D4** `./gradlew lint` passes with a baseline of zero new errors.

### Phase E — Real Kotlin tests (replace Python mocks)

> Executed together with Phase H, component by component: each engine class is rewritten to the corrected design and its JUnit tests land in the same step, so no test is written against code about to be replaced.

- [x] **E1** JUnit tests for `TemporalPlateTracker`, `RegionalSyntaxValidator` (via the C3 vectors), both decoders, `ThermalStateMachine`, `ExportHelper`, `ModelChecksumCatalog`/manifest and `ActiveLearningCollector`. *Verify:* `./gradlew testDebugUnitTest`.
- [x] **E2** Rectifier and preprocessing tests on the JVM using desktop OpenCV natives (test scope only). *Verify:* same command.
- [x] **E3** Delete the 11 Python mock "tests" of Kotlin code. *Verify:* `git ls-files 'android-client/*.py'` is empty.

### Phase F — ML pipeline made real

- [x] **F1** Synthetic factory: euroband codes (D, F, I, E, PL, UK), open-licensed TTF fonts with a Hershey fallback, two-line layouts, Albumentations degradations, and a **scene generator** that composites warped plates onto backgrounds and writes YOLO-pose labels with exact corners. *Verify:* generated labels pass `validate_dataset_integrity.py` at 100%.
- [x] **F2** `ingest_public_datasets.py`: CCPD converter (corner order starts bottom-right, reordered to TL, TR, BR, BL), a licence field on every source, and refusal of non-commercial sets unless `--allow-noncommercial`. *Verify:* unit test on CCPD filename fixtures.
- [x] **F3** Real detector training via Ultralytics with a separate dataset YAML and hyperparameter YAML. Smoke run on CPU over synthetic scenes, then export with `nms=True`. *Verify:* exported ONNX runs in onnxruntime and returns `[1, N, 18]`; corner error reported on a held-out synthetic split.
- [x] **F4** OCR baseline: pretrained `cct-xs-v2-global` from fast-plate-ocr (MIT), its contract written to `ocr_model_contract.json` (input layout, dtype, size, slots, alphabet). The fine-tune command is documented. *Verify:* exact-match accuracy measured on rendered crops and recorded in the manifest.
- [x] **F5** Real quantization (ORT dynamic INT8 for OCR, FP16 for the detector) with an accuracy delta check, and real `.ort` conversion via `onnxruntime.tools.convert_onnx_models_to_ort`. *Verify:* the quantized models run and their deltas are written to the manifest.
- [x] **F6** `artifacts/models/manifest.json` generated with SHA-256, size, contract, training provenance and a `quality` label (`smoke` / `candidate` / `production`). *Verify:* checksums match the files.
- [x] **F7** DVC: added as a dependency, `dvc init`, `dvc.yaml` pointing to real scripts. The remote is the owner's to configure. *Verify:* `dvc dag` renders.

- [!] **F4b** Algerian OCR: the pretrained model has 10 slots (11-digit DZ plates cannot fit) and scores 1% on 10-digit DZ renders. Needs a fine-tuned model with >= 11 slots trained on Algerian data (owner: D2/D3/D4).

### Phase G — Golden parity gate made real

- [x] **G1** Python reference pipeline (letterbox → detector → rectifier → OCR → validator) that mirrors the Kotlin code step for step. *Verify:* unit tests.
- [x] **G2** Golden suite regenerated: synthetic scenes with known corners and text (real-image slots reserved for D4), expected tensors and outputs produced by the reference pipeline. *Verify:* `images/` non-empty and manifest consistent.
- [x] **G3** `verify_golden_parity.py` runs real inference. It reports corner error, exact match with a 95% CI, and fails on threshold. *Verify:* passes with real models; fails if preprocessing is altered.
- [x] **G4** Kotlin JVM parity test: the Kotlin detector, rectifier and OCR run on the golden images (desktop ORT + OpenCV) and are compared with Python's expected outputs at fixed tolerances. *Verify:* `./gradlew :core-alpr-engine:testDebugUnitTest --tests '*Parity*'`.

### Phase H — Engine fixes (Kotlin)

- [x] **H1** Detector: letterbox (114 padding) and un-letterbox, bulk pixel conversion, output read through a `FloatBuffer`, best row by score, XNNPACK execution provider with CPU fallback, NNAPI removed.
- [x] **H2** OCR recognizer driven by `ocr_model_contract.json` (NHWC/NCHW, uint8/float, slots, alphabet). The CTC path is selectable.
- [x] **H3** Rectifier: per-region `two_line_max_aspect` replaces the fixed 2.2, so US single-line plates stay whole.
- [x] **H4** Tracker: plate identity by box IoU; the buffer resets when a different plate appears.
- [x] **H5** Validator: schema v4, regex enforced, fail closed for unknown regions, `ANY` mode.
- [x] **H6** Coordinator returns the rectified crop as JPEG bytes for saving and active learning, with no `Mat` leaking to callers.
  *Verify for H1–H6:* E- and G-phase tests green.

### Phase I — App wiring (scanner actually scans)

- [x] **I1** Hilt everywhere: `@HiltViewModel` + `@Inject`, Hilt plugin in feature modules, providers for ORT sessions and the coordinator loaded through the manifest.
- [x] **I2** Scanner screen: camera permission flow, CameraX `PreviewView`, `ImageAnalysis` (RGBA_8888, KEEP_ONLY_LATEST, background executor), rotation applied, ROI crop matching the reticle.
- [x] **I3** Overlay maps ROI corners into view coordinates. Real FPS and latency, torch toggle, haptic on lock.
- [x] **I4** Lock handling: same-plate dedup window, crop JPEG saved to app-private storage, record inserted once.
- [x] **I5** Settings applied (performance mode → thread count and cadence). Active learning OFF by default, behind a consent switch, wired to the collector.
- [x] **I6** History: thumbnails, CSV export as a file through `FileProvider`, delete-all.
  *Verify for I1–I6:* `assembleDebug` + unit tests green. A device run is an owner step (no emulator image here).

### Phase J — Data, privacy, security

- [x] **J1** Room: indices restored, `exportSchema=true` with a schema directory, no destructive migration in release.
- [x] **J2** Retention setting (auto-delete after N days) and delete-all. The database is excluded from backup. `PRIVACY.md` and a DPIA template.
- [x] **J3** Model integrity from the generated manifest; tampered files are rejected (test).

### Phase K — CI/CD

- [x] **K1** `ml-ci-parity.yml`: Python 3.12, pinned dependencies, pytest, spec conformance, real golden parity.
- [x] **K2** `android-ci-build.yml`: JDK 17, `gradle/actions/setup-gradle`, `./gradlew lint testDebugUnitTest assembleDebug`, a 16 KB alignment check (`zipalign -c -P 16`), the APK uploaded as an artifact.
- [x] **K3** `release-model-pack.yml`: on tag, build the manifest and attach the models.
  *Verify:* workflows pass `actionlint`-style YAML validation locally; the first push runs them.

### Phase M — Follow-ups found during execution

- [!] **M1** APK size: release APK is 67 MB; libonnxruntime.so is 32.6 MB and libopencv_java4.so 23.5 MB (plan v2/v3 promised 6-12 MB in total). Fix: an ONNX Runtime reduced-operator build for the two models (this is what the .ort format is for) and a trimmed OpenCV (core + imgproc + imgcodecs). Needs NDK builds.
- [!] **M2** Algerian OCR (see F4b).
- [ ] **M3** Use the OCR region head (66 countries) to pre-select syntax rules instead of a manual region picker.

### Phase L — Documentation and handoff

- [x] **L1** Root `README.md` (setup, commands, architecture), `THIRD_PARTY_LICENSES.md` (Ultralytics AGPL, datasets, fonts, ORT, OpenCV), decision log D1–D6.
- [x] **L2** Ledger updated with real verification commands. The audit doc gets a remediation-status note.

## 4. Order of execution

A → B → C → D → E → F → G → H → I → J → K → L. Within each phase, steps run in order. Phases H and I depend on F (model contracts), and G4 depends on D and F.

## 5. Definition of done for this branch

- `./gradlew lint testDebugUnitTest assembleDebug` green.
- `pytest ml-platform shared-specs` green.
- `verify_golden_parity.py` passes against **real** (smoke-quality) models and fails when the pipeline is broken.
- The readiness script reports exactly what passed, and marks owner-blocked items `[!]`.
- No step is marked done without its verification output.

## 5b. Status at end of execution (2026-10-23)

`scripts/verify_production_readiness.py`: **7/8 automated gates pass**; ACCURACY fails as it should
(smoke detector: 8.8 px mean corner error vs 2.2 px gate; 71% exact match, 95% CI 51-85%, vs 97%).
86 Python tests and 41 Kotlin tests pass. Owner decisions D1-D6 remain open.

Not verified here: on-device behaviour (no emulator image or phone), the first CI run (happens on
push), and real-world accuracy (no licensed real images).

## 6. Progress log

| Date | Step | Result |
| --- | --- | --- |
| 2026-10-22 | A1 | 22/22 tickets REOPENED, 0 CLOSED (`agent_ledger.py status`) |
| 2026-10-22 | A2 | grep for fake paths returns nothing in source; placeholder test_compiler.py removed |
| 2026-10-22 | A3 | 6 placeholder models deleted; parity gate exits 1: "model not found" |
| 2026-10-22 | A4 | readiness script: 0/7 automated gates, 6 owner decisions open, "Release ready: NO" |
| 2026-10-22 | C1 | schema v4 + JSON Schema; `validate_specs.py`: 8 regions, 9,200 generated plates agree with their regex; old UK regex correctly rejected |
| 2026-10-22 | C2 | rules fixed (UK Z, PL series letters + patterns, DE 1-2 digit and 5-letter forms, FR SS/000, DZ class digit + wilaya 69) |
| 2026-10-22 | C3 (Python) | 63 conformance vectors pass; found and fixed a first-match bug (exact reading now beats a corrected one) |
| 2026-10-22 | B2 (partial) | `alpr_ml` package: `syntax.py`, `plate_strings.py`; renderer uses it; 78 Python tests pass (scratch venv) |
| 2026-10-22 | cleanup | Owner instruction: delete scaffolding instead of patching it. Removed 11 Python mocks of Kotlin, fake OCR trainer + config + test, constant-only detector test, fabricated golden manifest, unused MENA alphabet, tracked sample PNGs, YAML-only CI checker (135 -> 88 tracked files) |
| 2026-10-22 | D1 | Gradle 9.8.2 wrapper (SHA-256 pinned), AGP 9.4.1 built-in Kotlin, Kotlin 2.3.21, KSP 2.3.12, Hilt 2.60.1, ORT 1.31.0, OpenCV 4.14.0; `./gradlew help` OK |
| 2026-10-22 | D2 | compileSdk 37 (AndroidX core 1.19 requires it), targetSdk 36; `./gradlew assembleDebug` BUILD SUCCESSFUL (first build ever); `zipalign -c -P 16` passes for all .so |
| 2026-10-22 | C4 | APK contains `assets/regional_syntax_rules.json` copied from shared-specs at build time; no committed duplicate |
| 2026-10-22 | C3 | Kotlin `RegionalSyntaxValidatorTest` runs the same 63 vectors as pytest: pass |
| 2026-10-22 | H2-H5, E1-E2 | Engine rewritten: contract-driven OCR (NHWC/NCHW, uint8/float, fixed-slot/CTC), Ultralytics-exact letterbox, bulk tensor packing, per-region two-line threshold (US never split), IoU plate identity in tracker, XNNPACK-or-CPU session factory (no NNAPI). 25 JVM tests pass with real desktop OpenCV natives |
| 2026-10-22 | B1 | Python 3.12.14 venv, pinned `requirements/core.txt` + `train.txt` (ORT 1.23.2, torch 2.2.2, ultralytics 8.4.184, fast-plate-ocr 1.1.0, dvc 3.67.1); 73 pytest pass; validate_specs OK |
| 2026-10-22 | F4 (finding) | Pretrained `cct-xs-v2-global` (MIT, 3.2 MB) real contract: input `uint8 [N,64,128,3]` RGB plain resize; output `plate [N,10,37]` softmax + `region [N,66]` softmax. Both plans assumed 160x64 / 9 slots |
| 2026-10-23 | P1 finding | Pretrained OCR reads stacked plates far better whole than split (PL 31 vs 11, DE 37 vs 16, FR 39 vs 11, UK 33 vs 4, out of 40). Two-line split removed from spec, Python and Kotlin; rectifier warps the whole plate to the OCR input |
| 2026-10-23 | F1 | `alpr_ml/synth`: OFL fonts, correct euroband codes (UK band without EU stars), 1- and 2-line layouts, Albumentations degradations, scene generator with exact corner labels (checked visually and by `validate_quad`) |
| 2026-10-23 | geometry | Old corner sort returned invalid orders on 15,382 of 20,000 random simple quads; angle-based sort: 0 |
| 2026-10-23 | F4 | OCR eval (synthetic, n=200/region, single frame, degraded): PL 0.71, FR 0.65, IT 0.70, DE 0.72, UK 0.72, ES 0.78, US 0.61, DZ 0.01 (validated exact match). Homoglyph correction adds 0-3 points, not the "up to 90%" claimed in plan v3 |
| 2026-10-23 | F5 (OCR) | Dynamic INT8: 3.34 MB -> 1.11 MB, accuracy within the 95% CI of FP32 in every region; INT8 is shipped |
| 2026-10-23 | F3 (smoke) | Ultralytics train -> val -> export pipeline verified end to end; exported contract `images [1,3,384,384] -> output0 [1,300,18]`; model metadata declares AGPL-3.0. FP32 detector is 10.4 MB (plan said 3.2 MB) |
| 2026-10-23 | I1-I6, J1-J3 | App rewired: Hilt ViewModels, manifest-verified model loading, CameraX preview + RGBA analysis (stride, rotation, ROI), overlay mapped to view space, dedup + crop saving, retention + delete-all, active learning opt-in, CSV export as a file (CRLF), backup excluded. 40 Kotlin tests pass; found and fixed a timestamp-0 sentinel bug in ThermalStateMachine |
| 2026-10-23 | F5 (.ort) | Real conversion works (ORTM flatbuffer, outputs identical, max diff 0.0) but the .ort is larger (1.16 vs 1.11 MB) and the app uses the full onnxruntime-android package, so ONNX is shipped; the converter stays tested |
| 2026-10-23 | F2 | CCPD ingester (bottom-right-first corners re-sorted), licence registry refusing UFPR/RodoSol without `--allow-noncommercial`; 5 tests |
| 2026-10-23 | F7 | `dvc init`; `dvc.yaml` rebuilt from real scripts (8 stages, synth -> train -> manifest -> golden); `dvc dag` renders |
| 2026-10-23 | K1-K3 | Workflows rewritten: Python 3.12 + pinned deps + parity gate; Gradle lint/tests/APK + offline-permission + 16 KB checks; tagged model-pack release requiring all gates. `actionlint` 1.7.12: no issues (first real run happens on push) |
| 2026-10-23 | privacy | Merged manifest contained INTERNET (onnxruntime-android 1.31.0) and ACCESS_NETWORK_STATE (media3-common); both stripped with `tools:node="remove"`, CI enforces it |
| 2026-10-23 | D4 | `./gradlew lint` passes with warnings-as-errors; fixed NonObservableLocale and pre-Android-12 backup rules; documented pins for targetSdk 36, arm64-only, OpenCV 4.x, ORT-JVM 1.23.2; Kotlin raised to 2.4.21 |
| 2026-10-23 | L1 | README.md, THIRD_PARTY_LICENSES.md, PRIVACY.md (DPIA checklist) |
| 2026-10-23 | L2 (ledger) | 22 legacy tickets SUPERSEDED with pointers to plan steps (`agent_ledger.py supersede`) |

| 2026-10-23 | D3 | `assembleRelease` with R8: BUILD SUCCESSFUL, output `app-release-unsigned.apk` (apksigner: no signature), so the debug key is never used |
| 2026-10-23 | packaging | Asset sync now copies only the manifest and the files it lists (the unused 3.2 MB FP32 OCR was being shipped); missing manifest fails the build |
| 2026-10-23 | F3 | Smoke detector: 12 epochs CPU on 1,000 synthetic scenes; pose mAP50-95 0.994 on synthetic val, but mean corner error 8.6 px (Ultralytics' own predict: 8.5 px, so the pipeline is not the cause) |
| 2026-10-23 | F5 (detector) | FP16 conversion fixed (stale value_info + NMS tail kept FP32); 10.9 -> 5.5 MB, corner error 8.54 vs 8.56 px FP32: FP16 shipped |
| 2026-10-23 | G2-G3 | Golden suite: 24 synthetic scenes (PNG) + Python outputs; found and fixed a rounding bug (0.001 px corner change moved OCR probabilities by 0.18). Python parity PASS (5e-7); accuracy FAIL (honest) |
| 2026-10-23 | G4 | Kotlin vs Python on all 24 images: max corner diff 7e-5 px, max OCR prob diff 5e-7. Tolerances tightened to 0.01 px / 1e-4 after a mutation test (1/255 -> 1/256 scaling) passed the original 0.5 px tolerance; now caught |
| 2026-10-23 | readiness | 7/8 gates pass; release ready: NO (accuracy + 6 owner decisions) |
