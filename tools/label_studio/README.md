# Correcting plate labels in Label Studio

Used for the Kaggle Blida photos (our independent real test set) and any other desktop batch.
Labelling here means **correcting** predictions: the plate outline and number are pre-filled.

## One-time start

```bash
cd ml-platform
LABEL_STUDIO_LOCAL_FILES_SERVING_ENABLED=true \
LABEL_STUDIO_LOCAL_FILES_DOCUMENT_ROOT="$PWD/raw_data/kaggle_amineipad/review" \
.labelstudio-venv/bin/label-studio start --port 8089
```

Open http://localhost:8089, create a local account (stays on this Mac), then:

1. **Create project** → name `kaggle-blida-test`.
2. **Labeling Setup** → *Custom template* → paste `tools/label_studio/plate_config.xml` → Save.
3. **Settings → Cloud Storage → Add Source Storage → Local files**, absolute path =
   the `raw_data/kaggle_amineipad/review` folder above, tick *Treat every bucket object as a source file* **off** → Save (do not sync).
4. **Import** → upload `raw_data/kaggle_amineipad/ls_tasks_100.json` (random 100 photos, ~45 min) or
   `ls_tasks.json` (all 419, ~2-3 h). Both are created by `label_studio.py prelabel` (run 2 models).

## Per image (~20-30 s)

1. The green polygon is the model's guess. Drag its **4 points** onto the plate's outer corners
   (any order; it is re-sorted automatically). No plate found? Draw one: select *plate*, click 4 corners.
2. Select the polygon → type the number **digits only, as printed** (`1234511816`).
3. Pick layout (1/2/3 lines), colour (yellow/white), and *unreadable* if you cannot read it.
4. Several plates in one photo: one polygon each. **Submit**.

## When done

Export → **JSON** → save as `raw_data/kaggle_amineipad/ls_export.json`, then:

```bash
.venv/bin/python data_engineering/label_studio.py import raw_data/kaggle_amineipad/ls_export.json \
    --images raw_data/kaggle_amineipad/review --out raw_data/kaggle_amineipad/labels
```

The command lists anything to fix (wrong point count, missing number).
