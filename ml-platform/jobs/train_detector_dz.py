"""
train_detector_dz.py
Colab job: fine-tune the 4-corner plate detector on the Algerian pack, export ONNX with embedded
NMS, and bundle results into /content/out_detector_dz.zip.

Expects /content/detector_dz.zip (data_engineering/build_detector_pack_dz.py) and optionally
/content/init.pt (weights to start from; default: Ultralytics yolo11n-pose.pt). Run with:
  jobs/colab_upload.sh dzocr datasets/detector_dz.zip /content/detector_dz.zip
  colab --auth=oauth2 upload -s dzocr artifacts/runs/detector_smoke/weights/best.pt /content/init.pt
  colab --auth=oauth2 exec -s dzocr -f jobs/train_detector_dz.py --timeout 14400 --env EPOCHS=150
"""

import glob
import json
import os
import shutil
import subprocess
import sys
import zipfile

WORK = "/content/dzdet"
EPOCHS = int(os.environ.get("EPOCHS", "150"))


def main():
    os.makedirs(WORK, exist_ok=True)
    with zipfile.ZipFile("/content/detector_dz.zip") as z:
        z.extractall(WORK)
    data_dir = f"{WORK}/detector_dz"
    with open(f"{WORK}/data.yaml", "w") as f:
        f.write(f"path: {data_dir}\ntrain: images/train\nval: images/val\nkpt_shape: [4, 3]\n"
                f"flip_idx: [1, 0, 3, 2]\nnames: {{0: license_plate}}\n")
    # Same versions as ml-platform/requirements/train.txt so export matches local tooling
    subprocess.run([sys.executable, "-m", "pip", "install", "-q", "ultralytics==8.4.184", "onnxslim==0.1.98", "onnx"], check=True)
    os.environ["YOLO_AUTOINSTALL"] = "False"
    from ultralytics import YOLO

    init = "/content/init.pt" if os.path.exists("/content/init.pt") else "yolo11n-pose.pt"
    print(f"starting from {init}", flush=True)
    model = YOLO(init)
    model.train(data=f"{WORK}/data.yaml", imgsz=384, epochs=EPOCHS, batch=64, patience=40, device=0,
                workers=4, cache="ram", degrees=10.0, perspective=0.0005, fliplr=0.5,
                project=f"{WORK}/runs", name="detector_dz", exist_ok=True, plots=False, verbose=False)
    best = f"{WORK}/runs/detector_dz/weights/best.pt"
    metrics = YOLO(best).val(data=f"{WORK}/data.yaml", imgsz=384, split="val", plots=False)
    onnx_path = YOLO(best).export(format="onnx", imgsz=384, nms=True, dynamic=False, simplify=True, opset=17)

    out = f"{WORK}/out"
    os.makedirs(out, exist_ok=True)
    shutil.copyfile(best, f"{out}/detector_dz_best.pt")
    shutil.copyfile(onnx_path, f"{out}/plate_detector_dz.onnx")
    for name in ("results.csv", "args.yaml"):
        src = f"{WORK}/runs/detector_dz/{name}"
        if os.path.exists(src):
            shutil.copyfile(src, f"{out}/{name}")
    summary = {"epochs_requested": EPOCHS, "init": init,
               "pose_mAP50_95": float(metrics.pose.map), "pose_mAP50": float(metrics.pose.map50),
               "box_mAP50_95": float(metrics.box.map), "box_mAP50": float(metrics.box.map50)}
    with open(f"{out}/summary.json", "w") as f:
        json.dump(summary, f, indent=2)
    with zipfile.ZipFile("/content/out_detector_dz.zip", "w", zipfile.ZIP_DEFLATED) as z:
        for path in glob.glob(f"{out}/*"):
            z.write(path, os.path.basename(path))
    print("DONE", json.dumps(summary), flush=True)


if __name__ == "__main__":
    main()
