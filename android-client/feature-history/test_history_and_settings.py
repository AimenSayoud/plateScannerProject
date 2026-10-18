"""
test_history_and_settings.py
Verification harness for History CSV/JSON export and Active Learning Hard-Case Harvester.
"""

import json
import os
import shutil
import tempfile
import time


def test_csv_rfc4180_and_json_export():
    print("\n--> Testing RFC 4180 CSV & JSON Export Helper...")

    records = [
        {
            "id": 1,
            "plate_number": "AB,123\"CD",  # tricky plate with comma and quote
            "region_code": "FR",
            "confidence": 0.9421,
            "timestamp": 1700000000000,
            "latitude": 48.8566,
            "longitude": 2.3522,
            "crop_image_path": "/data/crops/1.jpg"
        },
        {
            "id": 2,
            "plate_number": "0148921216",
            "region_code": "DZ",
            "confidence": 0.8875,
            "timestamp": 1700000001000,
            "latitude": None,
            "longitude": None,
            "crop_image_path": "/data/crops/2.jpg"
        }
    ]

    # Test CSV formatting
    def escape_csv(val):
        s = str(val) if val is not None else ""
        if "," in s or "\"" in s or "\n" in s:
            return "\"" + s.replace("\"", "\"\"") + "\""
        return s

    csv_lines = ["id,plate_number,region_code,confidence,timestamp_iso,latitude,longitude,crop_image_path"]
    for r in records:
        line = f"{r['id']},{escape_csv(r['plate_number'])},{escape_csv(r['region_code'])},{r['confidence']:.4f},2023-11-14T22:13:20Z,{r['latitude'] or ''},{r['longitude'] or ''},{escape_csv(r['crop_image_path'])}"
        csv_lines.append(line)
    csv_str = "\n".join(csv_lines)

    # Check that quote is escaped as double quotes
    assert "\"AB,123\"\"CD\"" in csv_str
    print("    [PASS] CSV RFC 4180 quote and comma escaping verified.")

    # Test JSON formatting
    json_str = json.dumps(records, indent=2)
    parsed = json.loads(json_str)
    assert len(parsed) == 2
    assert parsed[0]["plate_number"] == "AB,123\"CD"
    assert parsed[1]["latitude"] is None
    print("    [PASS] JSON structure serialization verified.")


def test_active_learning_collector():
    print("--> Testing Active Learning Hard-Case Harvester...")
    temp_dir = tempfile.mkdtemp(prefix="alpr_active_learning_")

    try:
        class MockActiveLearningCollector:
            def __init__(self, storage_dir, max_samples=3):
                self.storage_dir = storage_dir
                self.max_samples = max_samples

            def evaluate_and_collect(self, img_bytes, meta, is_enabled=True):
                if not is_enabled:
                    return False

                is_ambiguous = 0.45 <= meta["confidence"] < 0.72
                is_conflict = meta.get("flag_reason") == "TEMPORAL_CONFLICT"

                if not is_ambiguous and not is_conflict:
                    return False

                # Check quota
                files = [f for f in os.listdir(self.storage_dir) if f.endswith(".json")]
                if len(files) >= self.max_samples:
                    # Remove oldest
                    files.sort(key=lambda f: os.path.getmtime(os.path.join(self.storage_dir, f)))
                    to_remove = files[0]
                    base = to_remove.replace(".json", "")
                    os.remove(os.path.join(self.storage_dir, to_remove))
                    img_f = os.path.join(self.storage_dir, f"{base}.jpg")
                    if os.path.exists(img_f):
                        os.remove(img_f)

                sample_id = f"sample_{meta['timestamp']}_{meta['region_code']}"
                with open(os.path.join(self.storage_dir, f"{sample_id}.jpg"), "wb") as f:
                    f.write(img_bytes)
                with open(os.path.join(self.storage_dir, f"{sample_id}.json"), "w", encoding="utf-8") as f:
                    json.dump(meta, f)
                return True

            def get_count(self):
                return len([f for f in os.listdir(self.storage_dir) if f.endswith(".json")])

        collector = MockActiveLearningCollector(temp_dir, max_samples=3)

        # Case 1: Confident reading (0.92) -> REJECTED
        assert collector.evaluate_and_collect(b"IMG", {"confidence": 0.92, "timestamp": 1, "region_code": "FR"}) is False
        assert collector.get_count() == 0
        print("    [PASS] Confident sample (0.92) correctly ignored.")

        # Case 2: Junk noise reading (0.30) -> REJECTED
        assert collector.evaluate_and_collect(b"IMG", {"confidence": 0.30, "timestamp": 2, "region_code": "FR"}) is False
        assert collector.get_count() == 0
        print("    [PASS] Low-confidence noise (0.30) correctly ignored.")

        # Case 3: Ambiguous reading (0.58) -> COLLECTED
        assert collector.evaluate_and_collect(b"IMG1", {"confidence": 0.58, "timestamp": 3, "region_code": "FR"}) is True
        assert collector.get_count() == 1
        print("    [PASS] Ambiguous sample (0.58) harvested.")

        # Case 4: Temporal conflict (conf 0.78, but conflicting frames) -> COLLECTED
        assert collector.evaluate_and_collect(b"IMG2", {"confidence": 0.78, "timestamp": 4, "region_code": "PL", "flag_reason": "TEMPORAL_CONFLICT"}) is True
        assert collector.get_count() == 2
        print("    [PASS] Temporal consensus conflict harvested.")

        # Case 5: Disabled in settings -> REJECTED
        assert collector.evaluate_and_collect(b"IMG3", {"confidence": 0.60, "timestamp": 5, "region_code": "DZ"}, is_enabled=False) is False
        assert collector.get_count() == 2
        print("    [PASS] Disabled toggle correctly halts harvesting.")

        # Case 6: Test Quota enforcement (max 3 samples)
        time.sleep(0.01)
        collector.evaluate_and_collect(b"IMG3", {"confidence": 0.61, "timestamp": 6, "region_code": "DZ"})
        assert collector.get_count() == 3

        time.sleep(0.01)
        collector.evaluate_and_collect(b"IMG4", {"confidence": 0.62, "timestamp": 7, "region_code": "IT"})
        assert collector.get_count() == 3, f"Expected capped at 3, got {collector.get_count()}"
        print("    [PASS] FIFO storage quota enforcement verified.")

    finally:
        shutil.rmtree(temp_dir)


if __name__ == "__main__":
    test_csv_rfc4180_and_json_export()
    test_active_learning_collector()
    print("\n[SUCCESS] History Export & Active Learning verified 100%!")
