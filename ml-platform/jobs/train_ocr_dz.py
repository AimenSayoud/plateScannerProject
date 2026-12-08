"""
train_ocr_dz.py
Colab job: train the Algerian digits-only OCR with fast-plate-ocr, export ONNX, evaluate on the
real held-out test crops, and bundle everything into /content/out_ocr_dz.zip.

Expects /content/ocr_dz.zip (built by data_engineering/build_ocr_pack_dz.py). Run with:
  colab --auth=oauth2 new -s dzocr --gpu T4
  colab --auth=oauth2 upload -s dzocr ml-platform/datasets/ocr_dz.zip /content/ocr_dz.zip
  colab --auth=oauth2 exec -s dzocr -f ml-platform/jobs/train_ocr_dz.py --timeout 14400 --env EPOCHS=120
  colab --auth=oauth2 download -s dzocr /content/out_ocr_dz.zip ml-platform/artifacts/runs/ocr_dz/out_ocr_dz.zip
  colab --auth=oauth2 stop -s dzocr
"""

import csv
import glob
import json
import os
import shutil
import subprocess
import sys
import time
import urllib.request
import zipfile

WORK = "/content/dz"
DATA = f"{WORK}/ocr_dz"
OUT = f"{WORK}/out"
PRETRAINED = "https://github.com/ankandrew/cnn-ocr-lp/releases/download/arg-plates"
EPOCHS = int(os.environ.get("EPOCHS", "120"))
WIDTHS = [int(w) for w in os.environ.get("WIDTHS", "128,192").split(",")]
ALPHABET = "0123456789_"
SLOTS = 12


def sh(cmd, env=None):
    print(f"$ {' '.join(cmd)}", flush=True)
    proc = subprocess.Popen(cmd, stdout=subprocess.PIPE, stderr=subprocess.STDOUT, text=True, env=env)
    last = time.time()
    for line in proc.stdout:
        # Keras progress bars print constantly; keep epoch summaries and anything not a progress bar
        if "━" not in line or time.time() - last > 60 or "val_" in line:
            print(line.rstrip(), flush=True)
            last = time.time()
    if proc.wait() != 0:
        raise SystemExit(f"command failed: {cmd[0]} ... (exit {proc.returncode})")


def setup():
    os.makedirs(OUT, exist_ok=True)
    with zipfile.ZipFile("/content/ocr_dz.zip") as z:
        z.extractall(WORK)
    sh([sys.executable, "-m", "pip", "install", "-q", "fast-plate-ocr[train]==1.1.0", "onnxruntime"])
    for name in ("cct_xs_v2_global.keras", "cct_xs_v2_global_model_config.yaml"):
        urllib.request.urlretrieve(f"{PRETRAINED}/{name}", f"{WORK}/{name}")


def pick_backend() -> str:
    """TensorFlow if it sees the GPU (best ONNX export path), otherwise PyTorch."""
    probe = subprocess.run([sys.executable, "-c", "import tensorflow as tf;print(len(tf.config.list_physical_devices('GPU')))"],
                           capture_output=True, text=True)
    backend = "tensorflow" if probe.returncode == 0 and probe.stdout.strip().endswith("1") else "torch"
    print(f"TensorFlow GPU probe: {probe.stdout.strip() or probe.stderr.strip()[-200:]} -> backend {backend}", flush=True)
    return backend


def plate_config(width: int) -> str:
    path = f"{WORK}/plate_config_w{width}.yaml"
    with open(path, "w") as f:
        f.write(f"""max_plate_slots: {SLOTS}
alphabet: '{ALPHABET}'
pad_char: '_'
img_height: 64
img_width: {width}
keep_aspect_ratio: false
interpolation: linear
image_color_mode: rgb
""")
    return path


def evaluate(onnx_path: str, width: int) -> dict:
    import cv2
    import numpy as np
    import onnxruntime as ort

    sess = ort.InferenceSession(onnx_path, providers=["CPUExecutionProvider"])
    inp = sess.get_inputs()[0].name
    out_name = sess.get_outputs()[0].name
    results = {}
    for split in ("val", "test"):
        ok = total = 0
        by_len = {}
        with open(f"{DATA}/{split}.csv") as f:
            for row in csv.DictReader(f):
                img = cv2.cvtColor(cv2.imread(f"{DATA}/{row['image_path']}"), cv2.COLOR_BGR2RGB)
                x = cv2.resize(img, (width, 64), interpolation=cv2.INTER_LINEAR)[None].astype(np.uint8)
                probs = sess.run([out_name], {inp: x})[0].reshape(SLOTS, len(ALPHABET))
                text = "".join(ALPHABET[i] for i in probs.argmax(-1) if ALPHABET[i] != "_")
                hit = text == row["plate_text"]
                ok += hit
                total += 1
                n = str(len(row["plate_text"]))
                by_len.setdefault(n, [0, 0])
                by_len[n][0] += hit
                by_len[n][1] += 1
        results[split] = {"exact": ok / total, "n": total, "by_length": {k: f"{a}/{b}" for k, (a, b) in sorted(by_len.items())}}
    return results


def main():
    setup()
    env = dict(os.environ, KERAS_BACKEND=pick_backend())
    summary = {"epochs": EPOCHS, "slots": SLOTS, "alphabet": ALPHABET, "backend": env["KERAS_BACKEND"], "variants": {}}
    for width in WIDTHS:
        pc = plate_config(width)
        run_dir = f"{OUT}/w{width}"
        start = time.time()
        sh(["fast-plate-ocr", "train",
            "--model-config-file", f"{WORK}/cct_xs_v2_global_model_config.yaml",
            "--plate-config-file", pc,
            "--annotations", f"{DATA}/train.csv",
            "--val-annotations", f"{DATA}/val.csv",
            "--epochs", str(EPOCHS), "--batch-size", "128",
            "--early-stopping-patience", "25",
            "--weights-path", f"{WORK}/cct_xs_v2_global.keras",
            "--output-dir", run_dir, "--seed", "0"], env=env)
        best = sorted(glob.glob(f"{run_dir}/*/best.keras"))[-1]
        sh(["fast-plate-ocr", "export", "-m", best, "--plate-config-file", pc, "--format", "onnx",
            "--save-dir", run_dir], env=env)
        onnx_path = sorted(glob.glob(f"{run_dir}/**/*.onnx", recursive=True))[-1]
        shutil.copyfile(onnx_path, f"{OUT}/plate_ocr_dz_w{width}.onnx")
        shutil.copyfile(pc, f"{OUT}/plate_ocr_dz_w{width}_plate_config.yaml")
        shutil.copyfile(best, f"{OUT}/plate_ocr_dz_w{width}.keras")
        metrics = evaluate(f"{OUT}/plate_ocr_dz_w{width}.onnx", width)
        metrics["train_minutes"] = round((time.time() - start) / 60, 1)
        summary["variants"][f"w{width}"] = metrics
        print(json.dumps({f"w{width}": metrics}, indent=2), flush=True)

    with open(f"{OUT}/summary.json", "w") as f:
        json.dump(summary, f, indent=2)
    with zipfile.ZipFile("/content/out_ocr_dz.zip", "w", zipfile.ZIP_DEFLATED) as z:
        for path in glob.glob(f"{OUT}/*"):
            if os.path.isfile(path):
                z.write(path, os.path.basename(path))
        for path in glob.glob(f"{OUT}/w*/*/*.json") + glob.glob(f"{OUT}/w*/*/*.csv"):
            z.write(path, os.path.relpath(path, OUT))
    print("DONE", json.dumps(summary, indent=2), flush=True)


if __name__ == "__main__":
    main()
