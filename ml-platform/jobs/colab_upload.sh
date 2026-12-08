#!/usr/bin/env bash
# Uploads a large file to a Colab session in 40 MB chunks and reassembles it on the VM.
# Needed because `colab upload` rejects big single files (HTTP 400) and cannot create
# missing remote folders (HTTP 500). Verifies SHA-256 on both sides.
#   jobs/colab_upload.sh <session> <local file> <remote path>
set -euo pipefail
SESSION=$1 LOCAL=$2 REMOTE=$3
COLAB=${COLAB:-"$(dirname "$0")/../.colab-venv/bin/colab"}
c() { "$COLAB" --auth=oauth2 "$@"; }
TMP=$(mktemp -d)
trap 'rm -rf "$TMP"' EXIT
split -b 40m "$LOCAL" "$TMP/part_"
LOCAL_SHA=$(shasum -a 256 "$LOCAL" | cut -d' ' -f1)
PARTS_DIR="/content/.upload_$(basename "$REMOTE")"
echo "import os; os.makedirs('$PARTS_DIR', exist_ok=True); os.makedirs(os.path.dirname('$REMOTE') or '.', exist_ok=True)" | c exec -s "$SESSION" --timeout 60 >/dev/null
for p in "$TMP"/part_*; do
  c upload -s "$SESSION" "$p" "$PARTS_DIR/$(basename "$p")" | tail -1
done
REMOTE_SHA=$(printf 'import glob,hashlib,shutil\nparts=sorted(glob.glob("%s/part_*"))\nh=hashlib.sha256()\nwith open("%s","wb") as o:\n    for p in parts:\n        b=open(p,"rb").read(); o.write(b); h.update(b)\nshutil.rmtree("%s")\nprint(h.hexdigest())\n' "$PARTS_DIR" "$REMOTE" "$PARTS_DIR" | c exec -s "$SESSION" --timeout 600 | tail -1)
if [ "$REMOTE_SHA" != "$LOCAL_SHA" ]; then echo "checksum mismatch: local $LOCAL_SHA remote $REMOTE_SHA" >&2; exit 1; fi
echo "uploaded $LOCAL -> $REMOTE (sha256 $LOCAL_SHA)"
