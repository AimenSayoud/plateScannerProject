# Third-party licences

Checked 2026-10-22/24 against the sources linked below. "Ships" means the artefact is inside the APK.

## Models and code

| Component | Use | Licence | Ships | Notes |
| --- | --- | --- | --- | --- |
| [Ultralytics](https://github.com/ultralytics/ultralytics) YOLO11n-pose weights and trainer | Detector training; the exported detector | AGPL-3.0, or paid Enterprise licence | Yes (exported model) | The ONNX metadata declares `AGPL-3.0`. Fine for private testing; sharing the app needs the source published under AGPL, an Enterprise licence, or a permissive detector retrained on the same labels (decision D1). |
| [fast-plate-ocr](https://github.com/ankandrew/fast-plate-ocr) `cct-xs-v2-global-model` | Starting weights of the Algerian OCR; global OCR used to spot French plates in the Roboflow set | MIT | Yes (fine-tuned) | |
| [ONNX Runtime](https://github.com/microsoft/onnxruntime) | Inference (Android 1.31.0, Python/JVM tests 1.23.2) | MIT | Yes | |
| [OpenCV](https://opencv.org/license/) | Image processing (Android 4.14.0, JVM tests 4.9.0 via openpnp) | Apache-2.0 | Yes | |
| AndroidX, Jetpack Compose, CameraX, Room, DataStore, ExifInterface, Hilt/Dagger | App framework | Apache-2.0 | Yes | |
| Barlow Condensed, Roboto Condensed, Oswald ([Google Fonts](https://github.com/google/fonts)) | Synthetic plate rendering only | SIL OFL 1.1 (`ml-platform/alpr_ml/synth/fonts/OFL-*.txt`) | No | |
| [Label Studio](https://github.com/HumanSignal/label-studio) | Desktop label correction | Apache-2.0 | No | |

## Datasets

None of the images ship in the APK, but the shipped models are trained on them, so their terms
apply to the models.

| Dataset | Use | Licence | Notes |
| --- | --- | --- | --- |
| [LPA — License Plates of Algeria](https://github.com/mouadb0101/License_Plates_of_Algeria_Dataset) (Bensouilah et al., ICPRAM 2021), public sample | Detector and OCR training; OCR val/test | **Not stated** | Private testing only until the authors confirm terms (email draft: `docs/ALGERIA_PLAN.md` appendix A). Blocks any distribution of the current models (decision D2). |
| [Roboflow Universe: automatic-tr7s1/algeria-france](https://universe.roboflow.com/automatic-tr7s1/algeria-france) v1 | Detector training; OCR training (pseudo-labels) | CC BY 4.0 | Attribution required wherever the models are distributed: "algeria-france dataset by automatic-tr7s1, Roboflow Universe, CC BY 4.0". |
| [Kaggle: amineipad/algerian-license-plates-dataset](https://www.kaggle.com/datasets/amineipad/algerian-license-plates-dataset) | Independent real test set (never trained on) | MIT | |
| Synthetic Algerian plates and scenes (`ml-platform/alpr_ml/synth`) | Detector and OCR training | Ours | |
