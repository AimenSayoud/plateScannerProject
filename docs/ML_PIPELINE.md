# ML pipeline

How the two Algerian models are built, trained, checked and shipped. All commands run from
`ml-platform/` with `.venv/bin/python` (Python 3.12.14, pinned `requirements/core.txt` and `train.txt`).

```
raw_data/ (gitignored)                       datasets/ (gitignored)            Colab T4             artifacts/models/
 kaggle_amineipad ─ prepare_review_images ─► review/ ── label_studio prelabel ─► Label Studio (you) ─► frozen real test
 lpa_sample ───────┐
 roboflow_… ─ classify_roboflow_af ─┤─ build_detector_pack_dz ─► detector_dz.zip ─┐
 synthetic (alpr_ml/synth) ─────────┤─ build_ocr_pack_dz ──────► ocr_dz.zip ──────┤ jobs/run_dz_training.sh
 app exports ─ ingest_app_samples ──┘ (not yet merged into the packs)             ▼
                                                     train_detector_dz.py · train_ocr_dz.py
                                                                    │ downloaded to artifacts/runs/
                                       register_ocr_model · eval_detector ─► models + eval JSON
                                       build_model_manifest ─► manifest.json ─► build_golden_suite ─► APK
```

## 1. Data

All raw data lives in `ml-platform/raw_data/` and a private Drive folder. It is never committed,
because plate photos are personal data.

| Source | Folder | Content | Licence | Role |
| --- | --- | --- | --- | --- |
| **Kaggle** amineipad/algerian-license-plates-dataset | `raw_data/kaggle_amineipad/` | 419 photos, 4080×3060, Galaxy M34, Blida (wilaya 09), Mar-Apr 2025; no GPS | MIT | **Independent test set, never trained on.** `review/` = normalised copies (≤ 1,600 px, EXIF applied then stripped, `manifest.json`) |
| **LPA** public sample (Bensouilah et al., ICPRAM 2021) | `raw_data/lpa_sample/` | `Detector/`: 2,381 photos, 2,443 boxes (`x1 y1 x2 y2`), 45 wilayas. `recognition/`: 2,142 crops, text = file name | **not stated** | Detector + OCR training; OCR val/test. LPA's own splits share plates, so everything is re-split by plate number |
| **Roboflow** automatic-tr7s1/algeria-france v1 | `raw_data/roboflow_algeria_france/` | 1,298 photos, 1,548 boxes, Algerian and French mixed | CC BY 4.0 | `classification.json` keeps **988 Algerian photos (670 distinct plates)**; detector training and OCR pseudo-labels |
| **Synthetic** | `alpr_ml/synth/` | Rendered Algerian plates (white/yellow, 10-11 digits, space or hyphen separators, 3 OFL fonts) composited into scenes with exact corners; camera degradation | ours | Detector scenes, 20k OCR crops |

Checked overlaps:
- Roboflow plates ∩ Kaggle = 0.
- Roboflow plates ∩ LPA = 0.
- Kaggle (predicted) ∩ LPA = 0.

**Roboflow French/Algerian split** (`data_engineering/classify_roboflow_af.py`):
1. The global 37-character OCR reads each box. Two or more letters means French.
2. Every other box is read by the Algerian OCR. It counts as Algerian only if the reading passes
   the DZ rules with mean confidence ≥ 0.9.

Result: 988 Algerian, 268 French and 42 unsure images. A sample of 32 crops was checked by eye
and all were Algerian. The blue-band colour test misfires on Algerian plates with a blue strip, so
it is recorded but not used.

**Corners from boxes** (`alpr_ml/corner_refine.refine_box_to_corners`):
1. Lab colour is sampled at the box centre and a yellow mask is added.
2. A quad is fitted inside the box.
3. The quad is accepted only if fit IoU ≥ 0.85, box IoU ≥ 0.72, area is 0.6-1.25 of the box, and
   aspect is 1.2-7.

555 of 2,443 LPA boxes and 444 of 988 Roboflow boxes get corners. The rest train as boxes, with
corner visibility 0.

## 2. Training packs

| Pack | Builder | Contents (current) |
| --- | --- | --- |
| `datasets/detector_dz.zip` (532 MB) | `data_engineering/build_detector_pack_dz.py` | YOLO-pose, 1 class, 4 corners, images ≤ 960 px. Train: 2,145 LPA + 883 Roboflow + 1,800 synthetic. Val: 236 LPA + 105 Roboflow + 200 synthetic. Split by hash (LPA by image, Roboflow by plate numbers) |
| `datasets/ocr_dz.zip` (187 MB) | `data_engineering/build_ocr_pack_dz.py` | CSV `image_path,plate_text`. Train: 1,706 LPA crops ×4 + 988 Roboflow crops ×2 (pseudo-labels, train only) + 20,000 synthetic = 28,800 rows. Val 202 and test 219 are LPA crops only, split by plate number. 15 LPA labels failing the DZ rules go to `review.csv`, not to training |

The Kaggle photos are excluded from both packs on purpose.

## 3. Training on Colab (free T4)

```bash
# both jobs, detector first; run 2 settings shown
DET_INIT=artifacts/runs/detector_dz/run1/out/detector_dz_best.pt DET_EPOCHS=100 \
  jobs/run_dz_training.sh detector ocr > artifacts/runs/dz_training_pipeline.log 2>&1
```

`jobs/run_dz_training.sh` runs everything with the Colab CLI 0.7.5 (`.colab-venv`, `--auth=oauth2`):
1. Opens one T4 session.
2. Uploads each pack with `jobs/colab_upload.sh`, which sends 40 MB chunks, creates folders first
   and checks SHA-256, because large single uploads fail.
3. Runs each job.
4. **Downloads each result the moment its job ends.** Free Colab reclaims idle VMs, and once lost
   a finished model that way.
5. Always stops the VM, also on failure.

Outputs land in `artifacts/runs/{detector_dz,ocr_dz}/out_*.zip`. Earlier runs are kept in `run1/`.

| Job | Model | Settings | Time on T4 |
| --- | --- | --- | --- |
| `jobs/train_detector_dz.py` | Ultralytics 8.4.184 YOLO11n-pose | imgsz 384, batch 64, patience 40, cache RAM, rotate ±10°, perspective 0.0005, horizontal flip with `flip_idx [1,0,3,2]`; starts from `/content/init.pt`; exports ONNX (opset 17, NMS inside, onnxslim) | run 1: 150 epochs ≈ 55 min; run 2: 100 epochs ≈ 45 min |
| `jobs/train_ocr_dz.py` | fast-plate-ocr 1.1.0, `cct-xs-v2-global` architecture and weights | 64×192 RGB, 12 slots, alphabet `0123456789_`, batch 128, up to 120 epochs, early stop after 25; TensorFlow backend; exports ONNX and evaluates on val and test | ≈ 37-58 min |

Bootstrap only: `training/make_synthetic_detector_dataset.py` and `training/train_detector.py`
(the `dvc.yaml` stages `synth_detector_data`, `train_detector`) trained the first synthetic-only
"smoke" detector on CPU. Run 1 started from it.

## 4. Registering and checking models

```bash
# OCR: contract from YAML + graph, INT8 copy, exact match FP32 vs INT8 on the real test crops
python training/register_ocr_model.py --onnx artifacts/runs/ocr_dz/out/plate_ocr_dz_w192.onnx \
  --plate-config artifacts/runs/ocr_dz/out/plate_ocr_dz_w192_plate_config.yaml \
  --name plate_ocr_dz --eval-csv datasets/ocr_dz/test.csv

# Detector: copy, then corner accuracy on real (and synthetic) held-out images
cp artifacts/runs/detector_dz/out/plate_detector_dz.onnx artifacts/models/
python training/eval_detector.py --model artifacts/models/plate_detector_dz.onnx \
  --real datasets/detector_dz --split val --prefix lpa_ --out artifacts/models/plate_detector_dz_eval.json
python training/eval_detector.py --model artifacts/models/plate_detector_dz.onnx --region DZ   # synthetic

# Manifest (SHA-256, contracts, licence, quality, evaluation) and golden suite
python model_compiler/build_model_manifest.py --detector plate_detector_dz.onnx --ocr plate_ocr_dz_int8.onnx \
  --detector-quality candidate --ocr-quality candidate --detector-summary artifacts/runs/detector_dz/out/summary.json
python model_compiler/build_golden_suite.py --per-region 24 --regions DZ
python model_compiler/verify_golden_parity.py --gate all
(cd ../android-client && ./gradlew testDebugUnitTest --rerun)   # Kotlin parity with the new models
```

The same steps are in `dvc.yaml` as `register_ocr_dz`, `register_detector_dz`, `manifest` and
`golden_suite`. Training itself runs on Colab, so DVC starts from the downloaded outputs.

`--compare other.onnx` in `eval_detector.py` scores two models on the same images. The FP32/FP16
and run 1/run 2 comparisons were made this way.

**Quality labels** in the manifest are `smoke`, `candidate` or `production`. The app shows a
warning banner until both models are `production`.

## 5. Results

### OCR (real LPA test crops, 219 crops / 172 distinct plates, never trained on)

| Model | Exact match | 10-digit | 11-digit |
| --- | --- | --- | --- |
| Global `cct-xs-v2` (before) | 35.5% | — | 0/62 |
| DZ run 1, 64×128 | 94.5% | | 57/62 |
| DZ run 1, 64×192 | 94.5% | 149/157 | 58/62 |
| DZ run 2, 64×192, FP32 | 95.4% | 149/157 | 60/62 |
| **DZ run 2, INT8 (shipped)** | **95.0%** | | |

With n = 219, differences under about 3 points are within noise.

### Detector

| Model | Plate found, LPA val (236 photos) | Corner error, LPA val (55 plates with corners), mean / p95 % of width | Synthetic DZ (200 scenes), mean px |
| --- | --- | --- | --- |
| Smoke (synthetic only) | 22.5% | 7.3% / 19.4% | 7.4 |
| Run 1 | 97.0% | 2.84% / 5.3% | 3.0 |
| **Run 2 (shipped)** | **97.9%** | **2.80% / 5.7%** | **2.8** |

The real corner "ground truth" here comes from the box refiner, so it is approximate. The Kaggle
labels will be the first hand-corrected corners.

### End to end
- **Kaggle photos, by eye:** 19 of 24 random photos read exactly with run 2 (run 1: ~16 of a
  different 24; before: 1/40).
- **Exact score:** pending the Label Studio correction (`docs/ALGERIA_PLAN.md` step 2.7).
- **Phone:** first 5 real plates on the phone all correct.

### Tried and rejected
- **Two-pass zoomed re-detection.** It made corner error worse: 4.5% became 4.8-5.5%.
- **FP16 detector.** Equal accuracy, but it breaks the 0.01 px Kotlin parity guard (see ARCHITECTURE §3).

## 6. Label correction and new data

- **Kaggle test labels** (`tools/label_studio/README.md`):
  1. Generate pre-labels: `data_engineering/label_studio.py prelabel raw_data/kaggle_amineipad/review --out raw_data/kaggle_amineipad/ls_tasks.json`.
     This writes the plate outline and number from the current models.
  2. Correct them in Label Studio (`.labelstudio-venv`, port 8089).
  3. Convert the export to canonical labels: `label_studio.py import ls_export.json --images … --out raw_data/kaggle_amineipad/labels`.
     The command reports problems such as wrong point counts or missing numbers.
  4. `ls_tasks_100.json` is a fixed random subset of 100 photos. `ls_tasks_run1.json` keeps run 1's
     guesses for comparison.
- **App samples:** `data_engineering/ingest_app_samples.py <export.zip> --out datasets/app_samples`
  writes detector labels from the corners as labelled. It re-cuts OCR crops from those corners,
  splits by plate number, and reports text that fails the DZ rules.
- **Label audit:** `data_engineering/validate_dataset_integrity.py <labels_dir>` checks that every
  YOLO-pose label has 4 in-bounds, simple, clockwise corners.

## 7. Retraining recipe

1. Add new data. Then rebuild the packs:
   `python data_engineering/build_ocr_pack_dz.py` and `python data_engineering/build_detector_pack_dz.py`.
2. Archive the previous outputs: move `artifacts/runs/{detector_dz,ocr_dz}/out*` to `runN/`.
3. Train: `DET_INIT=<previous best.pt> DET_EPOCHS=100 jobs/run_dz_training.sh detector ocr` (≈ 1.5 h).
4. Compare with `eval_detector.py --compare` and the OCR summary. Then register, rebuild the
   manifest and golden suite, and run the Kotlin tests (section 4).
5. Build the APK and record the run in the progress log of `docs/ALGERIA_PLAN.md`.

## 8. Known gaps and next steps

- **Angled plates.** The detected outline is skewed and a digit is lost. Two ideas need the
  Kaggle labels to measure:
  - more real corner labels: app samples, Label Studio;
  - widening the outline slightly before reading, since crops looked tight on the phone.
- **App samples.** Not yet merged into the packs; this needs a small change to both builders.
- **Accuracy gate.** Still synthetic. Add a real `golden-test-suite/real/` part from licence-clean
  images (Kaggle MIT, own photos).
- **Before sharing.** Settle the detector licence (AGPL) and the LPA licence, and add the Roboflow
  CC BY attribution wherever the models are distributed.
