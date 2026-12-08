# Algeria-only plate model: plan and pipeline

Goal: an offline Android app that reads **Algerian** plates from live camera and from photos,
with a detector and an OCR model trained on real Algerian data, using free compute only.
Builds on branch `fix/remediation` (see `docs/history/REMEDIATION_PLAN.md`). What exists today is
described in `docs/ARCHITECTURE.md`, `docs/ML_PIPELINE.md` and `docs/ANDROID_APP.md`; this file is the
roadmap and the progress log (section 8).

Legend: **[ME]** I do it · **[YOU]** needs you · **[BOTH]** I prepare, you run one step · `[ ]` todo · `[x]` done

## 1. Target and success criteria

| Metric (on a frozen **real** Algerian test set, never trained on) | Today | Target |
| --- | --- | --- |
| Plate detection rate | 97.9% on LPA val (not frozen; Kaggle pending) | ≥ 97% |
| Corner error, % of plate width (mean) | 2.8% on LPA val (labels from the refiner) | ≤ 1.5% |
| OCR exact match per single crop | 95.0% INT8 on LPA test (219 crops) | ≥ 95% |
| End-to-end exact match, single photo | ~19/24 Kaggle by eye; exact number pending step 2.7 | ≥ 90% |
| Wrong locks in live mode (locked text ≠ truth) | — | ≤ 1% (a wrong lock is worse than no lock) |
| App inference latency on a mid-range phone | not measured | ≤ 80 ms per frame |

The format is confirmed by the DGSN specification image on the Kaggle dataset page:
`12345 - 118 - 16` = serial (5 digits) · vehicle category (1-9) + model year (2 digits) · wilaya.

## 1b. Baseline on real Algerian data (2026-10-23)

| Test | Result |
| --- | --- |
| Current OCR on 2,142 labelled LPA crops | 35.5% exact (39.3% after syntax correction); 10-digit plates 54%, **11-digit plates 0/721** (10 output slots) |
| Full pipeline on 40 Kaggle photos (visual check) | Detector found the plate in ~8/40 while reporting 0.6-0.85 confidence on wrong regions; **1/40 read correctly** |
| Colab via CLI 0.7.5 (oauth2) | **Free T4 allocates** (15 GB, CUDA, torch 2.11, Python 3.13, 75 GB disk); `exec`/`run` need `--timeout` (default 30 s) |

Revised order: train OCR v1 and detector v1 on LPA first (labels exist), use them to pre-label the
Kaggle photos, and keep Kaggle as the independent real test set (different camera, city, photographer).

## 2. Data sources

| # | Source | Content | Licence | Labels | Status |
| --- | --- | --- | --- | --- | --- |
| A | [Kaggle: amineipad/algerian-license-plates-dataset](https://www.kaggle.com/datasets/amineipad/algerian-license-plates-dataset) | 419 photos, Blida (09), 1.7 GB; white front / yellow rear plates | MIT | none | **downloaded** |
| B | [LPA dataset (Bensouilah et al., ICPRAM 2021)](https://github.com/mouadb0101/License_Plates_of_Algeria_Dataset) | Public part **downloaded**: 2,381 detection images (folders 003/011/012, boxes `x1 y1 x2 y2`) + 2,142 recognition crops (text = file name, `_1` = duplicate marker; 15 labels fail DZ rules). Full set (3,408 + 2,179) on request | not stated: private testing only until the authors answer | boxes + characters | [YOU] email (appendix A) |
| C | [Roboflow: amine2/algerian-license-plate-500](https://universe.roboflow.com/amine2/algerian-license-plate-500) | 516 images | — | — | **no longer available**: the amine2 workspace now holds only car-damage projects (also `algerian-license-plate-detecton`) |
| D | [Roboflow: automatic-tr7s1/algeria-france](https://universe.roboflow.com/automatic-tr7s1/algeria-france) | **downloaded**: 1,298 images (1,038/196/64), 1,548 plate boxes, no augmentation; mixed Algerian/French | CC BY 4.0 (confirmed by API; attribution required) | boxes | split by letters in the OCR reading |
| E | Your own photos | target 300+ cars, several wilayas, day/night | yours | labelled in app / Label Studio | [YOU] collect |
| F | Synthetic Algerian plates and scenes | unlimited | ours | exact | [ME] |

Checked and **not usable**: DZLP (IJEECS 2024): 820 crops, described by its authors as a proprietary
database. University theses (Boumerdès, Ouargla, Guelma): no public data found.

Source A inspected (2026-10-23): 419 full-resolution photos (4080×3060, Galaxy M34, 31 Mar-4 Apr 2025,
EXIF rotation on 417, **no GPS data**) plus 419 640×640 resized copies (`Matricules_small`, unused: stretched,
low resolution). What the photos show:
- **Front plates are white, rear plates are yellow** (the DZLP paper is right; the Kaggle description has it reversed).
- **6-digit serials are common** (`074597 119 16`, `014605-110 34`), so 11-digit plates are normal, not rare.
- Separators vary (spaces or a hyphen); fonts vary (condensed and regular).
- Bias: almost all wilaya 09 (Blida), daytime, parked cars from standing height. Own photos (E) must add
  other wilayas, night, angles and distances.

Privacy: plate photos are personal data. Raw data lives only in `ml-platform/raw_data/` (gitignored)
and in a private Drive folder; EXIF (including GPS) is stripped at ingestion; nothing goes into git.

## 3. Pipeline

```
 A Kaggle   B LPA   C/D Roboflow   E own photos            F synthetic DZ
     │        │          │              │                       │
     └────────┴──────────┴──────────────┘                       │
                     │ S1 acquire (per-source folder + SOURCE.json: licence, url, sha256)
                     ▼
             S2 normalise: EXIF orientation, strip EXIF/GPS, resize ≤1600 px, perceptual-hash dedup
                     ▼
             S3 pre-label: smoke detector + corner refinement (boxes -> corners for C/D)
                     ▼
             S4 human correction  ◄── app label mode / Label Studio (keypoints + text)
                     ▼
             S5 QA: corner integrity, DZ syntax check on text, contact-sheet review of 5%
                     ▼
             S6 split by source/session AND plate number -> train / val / frozen test
               ┌─────────────┴──────────────┐
               ▼                            ▼
   S7 detector set (YOLO-pose)     S8 OCR set (rectified crops + text CSV) ◄── F
     + synthetic DZ scenes ◄── F            │
               ▼                            ▼
   S9  train detector (GPU)        S10 train DZ OCR (GPU)
               └─────────────┬──────────────┘
                             ▼
             S11 evaluate on frozen real test (per condition) — release gates
                             ▼
             S12 package: FP16/INT8, manifest, golden real subset, Kotlin parity, APK
                             ▼
             S13 field test ──► hard cases + label-mode corrections ──► back to S4
```

Every stage is a script with a verification check and a `dvc.yaml` stage, as in the remediation plan.

## 4. Compute and storage

| Need | Choice | Notes |
| --- | --- | --- |
| GPU training | **Colab via `colab` CLI** (0.7.5 in `ml-platform/.colab-venv`, `--auth=oauth2`) | Free T4 allocates; one GPU session at a time. `jobs/run_dz_training.sh` provisions, uploads packs, trains, downloads results and releases the VM |
| GPU fallback | Kaggle notebooks (~30 GPU h/week, quota shown in account settings) | `kaggle` CLI pushes notebooks and fetches outputs |
| Last resort | This Mac's CPU | OCR training is small enough to run overnight; detector fine-tune ~3 h for 1k images |
| Dataset storage | Google Drive, mounted on this Mac at `~/Library/CloudStorage/GoogleDrive-…/My Drive/plateScanner/` | Private folder; I write compact training packs there |
| Moving data to the VM | Option 1: `colab drivemount` (needs you once per session, interactive). Option 2: `colab upload` of a compact pack (~300-500 MB) | Packs are pre-processed (resized detector images, pre-cut OCR crops) to stay small |

## 5. Model design

**Detector.** YOLO11n-pose, 1 class, 4 corners, input 384. Fine-tuned from the current smoke weights
on real Algerian photos + synthetic Algerian scenes (keeps rare angles and night). AGPL is fine for
testing (decision D1 before sharing the app). Exported FP16 with FP32 NMS (already working).

**OCR: dedicated Algerian model** trained with fast-plate-ocr (`train` CLI confirmed: model config,
plate config, CSV `image_path,plate_text`, `--weights-path` for pretrained init, `export`).

| Setting | Choice | Why |
| --- | --- | --- |
| Alphabet | `0123456789_` (10 digits + pad) | Algerian plates are digits only; fewer classes = less data needed |
| Slots | 12 | 10- and 11-digit plates plus margin (current model has only 10) |
| Input | candidates 64×192 and 64×256, RGB, uint8 NHWC | Longest plates in our regions; more pixels per digit than 128. Pick by validation accuracy |
| Init | (a) from `cct-xs-v2-global` weights with new head, (b) from scratch | Keep the better one on validation |
| Training | synthetic pre-training (~50k crops) → real fine-tuning (+ hard synthetic 20%) | Curriculum from plan v3, now with real data |
| Letters | none in v1 | If the label audit finds lettered plates (temporary, diplomatic), add them in v2 |

**Validation rules** (`shared-specs`): 10/11 digits, category digit 1-9, wilaya 01-69 (codes 59-69 from Jan 2027).

**App: Algeria-only build.** Region fixed to DZ, ships only the DZ OCR + rules (smaller APK, simpler UI).
The multi-region code stays (spec `ocr_pack`), so other countries can come back later.

## 6. Steps

### Phase 0 — Setup and checks

- [ ] **0.1 [ME]** Commit the remediation branch in phases, then start `feat/algeria-model`.
- [x] **0.2 [YOU] Colab auth (one-time, browser):** done via the CLI's oauth2 login (no gcloud needed); `brew install --cask google-cloud-sdk`, then
  `gcloud auth application-default login --scopes=openid,https://www.googleapis.com/auth/cloud-platform,https://www.googleapis.com/auth/userinfo.email,https://www.googleapis.com/auth/colaboratory`
- [x] **0.3 [ME]** `colab sessions`, then `colab run --gpu T4` on a 1-minute probe script (prints GPU name, then releases). If no T4: Kaggle route (0.4).
- [ ] **0.4 [YOU, only if Colab has no GPU]** Kaggle → Settings → Create New Token → save as `~/.kaggle/kaggle.json` (also lets me download source A directly).
- [ ] **0.5 [ME]** Create the private Drive folder `plateScanner/` (`raw/`, `packs/`, `runs/`) through the local mount.

### Phase 1 — App tools for testing and labelling (no dependencies)

- [x] **1.1 [ME] Photo mode:** take a photo or pick from the gallery; run the single-frame pipeline.
- [x] **1.2 [ME] Debug view:** outline + score, rectified crop, raw OCR with per-digit confidence, validated text.
- [x] **1.3 [ME] Label mode:** drag the 4 corners, type the true number, save (image + YOLO-pose label + crop + text).
- [x] **1.4 [ME] Export:** zip of samples + active-learning hard cases via the share sheet (save to Drive).
- [x] **1.5 [ME] Algeria-only app:** region fixed to DZ, digits-only keyboard in label mode, DZ display format `12345 118 16`.
  *Verify:* unit tests for label files; you test 5 gallery photos.

### Phase 2 — Data

- [x] **2.1 [YOU]** Kaggle download (verified: 1,729,797,482 bytes as listed, zip test OK), moved into `ml-platform/raw_data/kaggle_amineipad/` (gitignored).
- [ ] **2.2 [YOU]** Send the LPA email (appendix A). Optional: Roboflow account + API key (C, D).
- [~] **2.3 [ME] S1-S2:** ingestion scripts per source with `SOURCE.json`; EXIF/GPS strip; dedup; inventory report (counts, plate colours, 1/2/3-line, resolution).
- [ ] **2.4 [ME] Label audit of source A:** count layouts, colours, lettered plates; adjust the syntax spec and the synthetic generator to what real plates show.
- [~] **2.5 [ME] S3 pre-labelling:** smoke detector + corner refinement; for box-only sources, corners from contour fitting inside the box. Pre-filled text from the current OCR is **not** used (too unreliable for DZ); text starts empty.
- [x] **2.6 [ME]** Install and configure Label Studio locally (keypoint template: 4 named corners + text + layout + colour), import pre-labels.
- [ ] **2.7 [YOU] S4 correction — PENDING (you, later).** Pre-labels from run 2 are ready. Start Label Studio
  (command in `tools/label_studio/README.md`), open http://localhost:8089, and import **either**
  `ml-platform/raw_data/kaggle_amineipad/ls_tasks_100.json` (random 100 photos, ~45 min, score ±8 pts) **or**
  `ls_tasks.json` (all 419, ~2-3 h, score ±4 pts). Fix corners and numbers, export JSON to
  `raw_data/kaggle_amineipad/ls_export.json`, tell me. I then compute exact end-to-end accuracy for run 1
  (`ls_tasks_run1.json`) and run 2, and test widening the outline before reading (crops looked tight on the phone).
- [ ] **2.8 [YOU] Own photos (E):** shot list in appendix B; first 100 cars, then up to 300.
- [ ] **2.9 [ME] S5 QA + S6 split:** integrity audit, DZ syntax check of every text (flags typos), contact sheets; grouped split so one car or session never spans splits; freeze the test set (≥ 150 real cars, mixed sources).
- [ ] **2.10 [ME] Synthetic Algerian v2 (F):** layouts, colours, fonts and spacing measured from the real crops; 1/2/3-line; ~50k OCR crops + ~2k scenes.

### Phase 3 — Training (GPU)

- [x] **3.1 [ME]** Training packs: compact detector pack (YOLO-pose, images ≤ 960 px) and OCR pack (pre-cut crops + CSV), with sha256 manifests, copied to Drive `packs/`.
- [x] **3.2 [ME]** Remote job scripts `jobs/train_detector_dz.py`, `jobs/train_ocr_dz.py`: install pinned deps, fetch pack, train, export ONNX, write metrics JSON.
- [x] **3.3 [BOTH]** Run on Colab T4 (`colab run --gpu T4 jobs/...`); if data is on Drive, you run `colab drivemount` once when prompted. Results downloaded to `ml-platform/artifacts/runs/`.
- [x] **3.4 [ME] S9 detector:** fine-tune from smoke weights, ~150 epochs at 384; keep the best by real-val corner error.
- [x] **3.5 [ME] S10 OCR:** (done: 64×128 and 64×192 from pretrained; 192 kept; scratch init and 256 not run) run the 2×2 grid (input 64×192 / 64×256 × init pretrained / scratch), synthetic pre-train → real fine-tune; keep the best by real-val exact match; INT8 export and re-check.

### Phase 4 — Evaluation and packaging

- [ ] **4.1 [ME] S11:** end-to-end evaluation on the frozen test set, broken down by plate colour, 1/2/3-line, distance, angle, day/night; wrong-lock rate from multi-frame replays.
- [ ] **4.2 [ME]** Golden suite gets a `real/` part (licence-clean images only: source A (MIT) and your photos); gates switch to real-image thresholds (section 1).
- [x] **4.3 [ME] S12:** manifest (`quality: candidate`), Kotlin-vs-Python parity on real images, APK build.

### Phase 5 — Field test loop

- [~] **5.1 [YOU]** (signed release APK installed 2026-10-24; first 5 plates read correctly) Install (`adb install -r …/app-debug.apk`), test 50 cars live + photo mode, correct misreads in label mode, export the zip to Drive.
- [ ] **5.2 [ME]** Ingest the zip (S1-S6), report per-condition accuracy, retrain (Phase 3). Repeat until section 1 targets hold.

### Phase 6 — Before giving the app to anyone

- [ ] **6.1 [YOU]** Detector licence (AGPL: publish source / Enterprise / permissive model retrained on the same labels).
- [ ] **6.2 [YOU]** Dataset licences confirmed for everything used (LPA terms, Roboflow CC BY attribution).

## 7. What I need from you, in order

| Status | What | Time |
| --- | --- | --- |
| done | Colab auth (0.2), Kaggle download (2.1), Roboflow key (2.2) | — |
| **pending** | **Label Studio correction of the Kaggle photos (2.7): 100-photo subset or all 419** | 45 min or 2-3 h |
| pending | Send the LPA email (appendix A); needed before the models can be shared | 5 min |
| ongoing | Use the app; when it misreads, fix it in the Photo tab, save, and export the zip now and then (5.1) | outings |
| ongoing | Own photos: other wilayas, night, angles (2.8, appendix B) | outings |
| later | Rotate the Roboflow key (it was pasted in chat); back up the release key (`~/.android/keystores/platescanner-release.jks` + `android-client/keystore.properties`) | 5 min |
| before sharing | Licence decisions (6.x) | — |

## Appendix A — Email for the LPA dataset

> Subject: Request for the License Plates of Algeria (LPA) dataset
>
> Hello Dr. Bensouilah,
>
> I am building an offline Algerian licence-plate recognition app and found your LPA dataset
> (github.com/mouadb0101/License_Plates_of_Algeria_Dataset, ICPRAM 2021). Could you share the full
> detection and recognition sets? I would also like to know the licence: may the data be used to train
> a model in an app that might later be distributed, and what attribution do you require? I will cite
> your paper as requested.
>
> Thank you,
> [your name]

## Appendix B — Shot list for your own photos

- Both colours (yellow and white), front and rear; 1-, 2- and 3-line plates (motorcycles, trucks).
- Distances 1, 2, 3, 5 m; angles straight, 20°, 40° from the side; slightly above and below.
- Light: daylight, shade, backlit/sunset, street light at night, phone torch.
- Hard cases: dirty, bent, faded, partly covered, plate frames, unusual fonts or spacing.
- Many wilayas (last two digits), 5- and 6-digit serials, old and new vehicles.
- Avoid faces; photos stay private.

## Appendix C — Labelling conventions

- Corners clockwise from the plate's top-left: TL, TR, BR, BL, on the plate's outer edge (not the frame).
- Text: digits only, exactly as printed, no spaces or hyphens (`1234511816`).
- Layout (1/2/3 lines) and colour (yellow/white) recorded per plate.
- Unreadable: "skip". Partly hidden: corners only, text "?".

## 8. Progress log

| Date | Step | Result |
| --- | --- | --- |
| 2026-10-23 | 0.3 | Colab CLI 0.7.5 (own venv, oauth2): free T4 allocates; one GPU session at a time. Uploads: >40 MB single files are refused (400) and missing folders give 500, so `jobs/colab_upload.sh` chunks + reassembles + checks SHA-256 |
| 2026-10-23 | 2.1-2.3 | Kaggle 419 photos verified and normalised (EXIF rotation, no GPS, 1,600 px). LPA public part: 2,381 detection images + 2,142 crops; LPA's own splits leak (70 train/val, 38 train/test shared plates), re-split by plate: 0 overlap |
| 2026-10-23 | baseline | Current OCR on 2,142 real crops: 35.5% (11-digit: 0/721). Pipeline on 40 Kaggle photos: 1/40 |
| 2026-10-23 | 3.5 (smoke) | Algerian OCR (12 slots, digits, from cct-xs-v2 weights) after 1 epoch: 63.5% on the real test split, 11-digit 42/62 |
| 2026-10-23 | 3.5 (running) | Full run on T4: real-val plate accuracy ~96-97% at epoch 30-40 (w128); w192 next |
| 2026-10-23 | 2.5 | Box -> corner refinement (Lab colour from the box centre + quad fit); conservative: 555 of 2,443 LPA boxes get corners, the rest train boxes only (keypoint visibility 0). Detector pack: 2,381 LPA + 2,000 synthetic DZ scenes, 4,443 labels valid |
| 2026-10-23 | 1.1-1.4 | App photo mode: camera/gallery, debug view (score, crop, per-digit confidence, validation), label mode (drag corners, re-read, digits-only text, layout/colour, unreadable), zip export. Builds; `StillAnalysisTest` matches Python on 24 golden images. Not yet tried on a phone |
| 2026-10-23 | tools | `label_studio.py` prelabel/import (+ test), `tools/label_studio/README.md`, `ingest_app_samples.py` (+ test) |
| 2026-10-23 | 3.5 | OCR finished both variants (early stop at 54 / 63 epochs): w128 val 97.0% / **test 94.5%** (11-digit 57/62); w192 val **99.0%** / **test 94.5%** (11-digit 58/62). w192 chosen |
| 2026-10-23 | incident | The Colab VM was reclaimed while results waited for a manual download; model files lost (metrics kept in the log). Fix: `jobs/run_dz_training.sh` downloads each result as soon as its job ends and always stops the VM. Retraining w192 |
| 2026-10-23 | 2.3 (D) | Roboflow algeria+france downloaded (key kept in the environment only). French = OCR reads >= 2 letters (blue-band test rejected: misfires on Algerian plates with a blue strip); first pass: 332 Algerian, 293 French, 673 candidates pending the Algerian OCR |
| 2026-10-23 | 1.5 | App is Algeria-only: default region DZ, region picker hidden with a single pack |
| 2026-10-24 | 3.4-3.5 | Colab pipeline (detector 150 epochs, then OCR w192 retrain) ran unattended 22:38-00:37 and downloaded both results. OCR retrain reproduced test **94.5%** (11-digit 58/62); INT8 loses 0.0 pts (1.0 MB) |
| 2026-10-24 | 4.1 | Detector on real LPA val (236 photos): plate found **97.0%** (old: 22.5%); corner error 2.8% of plate width mean, 5.3% p95 (on the 55 plates whose corners are labelled). Synthetic DZ: 3.0 px mean (old 7.4). `eval_detector.py --real` added |
| 2026-10-24 | 4.2 | FP16 detector matches FP32 accuracy but one FP16 rounding step moves a corner 0.10 px, breaking the 0.01 px Kotlin parity tolerance (sized to catch a 1/255 vs 1/256 bug). Shipping **FP32** (10.9 MB, +5.4 MB APK); Kotlin parity 1.2e-4 px, all 45 JVM tests pass. Golden suite regenerated (DZ). Accuracy gate still fails: 22/24 exact on synthetic DZ scenes |
| 2026-10-24 | 4.3 | Kaggle prelabels: plate found in 415/419 photos. Visual check of 24: ~16 read exactly (old pipeline: 1/40). Misses are mostly skewed corners on angled plates. Two-pass zoom re-detection tried and rejected (corner error 4.5% -> 4.8-5.5%) |
| 2026-10-24 | 2.3 (D) | Roboflow confirmed with the Algerian OCR (DZ-valid, confidence >= 0.9): **988 Algerian images / 670 unique plates**, 268 French, 42 unsure; 32 sampled crops all Algerian. 0 plate overlap with Kaggle and LPA. Added to both packs (OCR: train-only pseudo-labels, x2) for the next run |
| 2026-10-24 | 3.4-3.5 (run 2) | With Roboflow added (detector 100 epochs from run 1, OCR w192 from global weights; 01:10-02:40). OCR test **95.4%** FP32 / 95.0% INT8 (11-digit 60/62; INT8 drop 0.46 pt, within the 0.5 rule). Detector on LPA val: found 97.9% (run 1 97.0%), corner error 2.8% of width (same); synthetic DZ 2.82 px (2.98). Registered; Kotlin parity 1.2e-4 px, golden 24/24 exact, accuracy gate fails only on corner error (2.72 > 2.2 px). Run 1 kept in `artifacts/runs/*/run1` |
| 2026-10-24 | 4.3 (run 2) | Kaggle prelabels regenerated (plate found 417/419); visual check of another 24: 19 exact. Run 1 and 2 read 124 of 417 photos differently; both kept (`ls_tasks_run1.json`) so the corrected labels can score both exactly |
| 2026-10-24 | 5.1 | Signed release APK (local key in `~/.android/keystores`) installed on your phone; first 5 real plates read correctly |
| 2026-10-24 | cleanup | Removed the scaffold's fake ticket ledger, the CCPD (Chinese plates) ingester and the unused `.ort` converter; regrouped history docs under `docs/history/`; tool venvs gitignored; `hiltViewModel` deprecation fixed. New docs: README, `docs/ARCHITECTURE.md`, `docs/ANDROID_APP.md`, `docs/ML_PIPELINE.md`. Readiness: 7/8 gates (accuracy: corner error 2.72 > 2.2 px), 5 owner decisions open. Label Studio test (2.7) recorded as pending |
