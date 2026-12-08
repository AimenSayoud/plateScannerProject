#!/usr/bin/env bash
# Runs the Algerian training jobs on one Colab T4 and downloads every result the moment its job
# finishes (free Colab reclaims idle VMs, so nothing may wait for a later manual download).
# The VM is always released at the end, also on failure.
#   jobs/run_dz_training.sh [detector] [ocr]      (default: both, detector first)
# DET_INIT (default: the synthetic smoke detector) and DET_EPOCHS (default 150) choose the
# detector's starting weights and length, e.g. DET_INIT=artifacts/runs/detector_dz/run1/out/detector_dz_best.pt.
set -euo pipefail
cd "$(dirname "$0")/.."
SESSION=dzgpu
COLAB=.colab-venv/bin/colab
c() { "$COLAB" --auth=oauth2 "$@"; }
JOBS=${*:-detector ocr}
DET_INIT=${DET_INIT:-artifacts/runs/detector_smoke/weights/best.pt}
DET_EPOCHS=${DET_EPOCHS:-150}
mkdir -p artifacts/runs/detector_dz artifacts/runs/ocr_dz

c new -s "$SESSION" --gpu T4
trap 'c stop -s "$SESSION" || true' EXIT

for job in $JOBS; do
  case $job in
    detector)
      jobs/colab_upload.sh "$SESSION" datasets/detector_dz.zip /content/detector_dz.zip
      c upload -s "$SESSION" "$DET_INIT" /content/init.pt
      c exec -s "$SESSION" -f jobs/train_detector_dz.py --timeout 14400 --env EPOCHS="$DET_EPOCHS" \
        > artifacts/runs/detector_dz/colab_train.log 2>&1
      c download -s "$SESSION" /content/out_detector_dz.zip artifacts/runs/detector_dz/out_detector_dz.zip
      echo "detector done: $(date)"
      ;;
    ocr)
      jobs/colab_upload.sh "$SESSION" datasets/ocr_dz.zip /content/ocr_dz.zip
      c exec -s "$SESSION" -f jobs/train_ocr_dz.py --timeout 10800 --env EPOCHS=120 --env WIDTHS=192 \
        > artifacts/runs/ocr_dz/colab_train_w192.log 2>&1
      c download -s "$SESSION" /content/out_ocr_dz.zip artifacts/runs/ocr_dz/out_ocr_dz.zip
      echo "ocr done: $(date)"
      ;;
    *) echo "unknown job $job" >&2; exit 2 ;;
  esac
done
