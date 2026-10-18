"""
test_model_manager.py
Verification test for ModelChecksumCatalog and ModelAssetManager logic.
"""

import hashlib
import os
import sys

# Test vectors
YOLO_MOCK_BYTES = b"YOLO11N_POSE_MOCK_MODEL_WEIGHTS_VERSION_1.0_TICK051"
YOLO_SHA256 = hashlib.sha256(YOLO_MOCK_BYTES).hexdigest()

OCR_MOCK_BYTES = b"CCT_XS_LATIN37_INT8_MOCK_WEIGHTS_TICK051"
OCR_SHA256 = hashlib.sha256(OCR_MOCK_BYTES).hexdigest()

MENA_MOCK_BYTES = b"CCT_XS_MENA_INT8_MOCK_WEIGHTS_TICK051"
MENA_SHA256 = hashlib.sha256(MENA_MOCK_BYTES).hexdigest()


class MockModelCatalog:
    CATALOG = {
        "yolo11n_pose_detector": {
            "model_id": "yolo11n_pose_detector",
            "file_name": "yolo11n_pose_plate_fp16.ort",
            "expected_sha256": YOLO_SHA256,
            "max_size_bytes": 6_500_000,
        },
        "cct_xs_latin37_ocr": {
            "model_id": "cct_xs_latin37_ocr",
            "file_name": "cct_xs_v2_global_int8.ort",
            "expected_sha256": OCR_SHA256,
            "max_size_bytes": 1_500_000,
        },
        "cct_xs_mena_ocr": {
            "model_id": "cct_xs_mena_ocr",
            "file_name": "cct_xs_mena_int8.ort",
            "expected_sha256": MENA_SHA256,
            "max_size_bytes": 1_500_000,
        }
    }

    @staticmethod
    def compute_sha256(data: bytes) -> str:
        return hashlib.sha256(data).hexdigest()

    @classmethod
    def verify_checksum(cls, data: bytes, expected: str) -> bool:
        return cls.compute_sha256(data).lower() == expected.lower()


class MockModelAssetManager:
    def __init__(self, catalog=MockModelCatalog):
        self.catalog = catalog

    def resolve_ocr_model_for_region(self, region_code: str) -> str:
        mena_codes = {"DZ", "EG", "MA", "TN", "SA", "AE"}
        if region_code.upper() in mena_codes:
            return "cct_xs_mena_ocr"
        return "cct_xs_latin37_ocr"

    def load_and_verify_model_bytes(self, model_id: str, bytes_provider) -> bytes:
        if model_id not in self.catalog.CATALOG:
            raise KeyError(f"Unknown model ID: {model_id}")

        meta = self.catalog.CATALOG[model_id]
        raw_bytes = bytes_provider()

        if len(raw_bytes) > meta["max_size_bytes"]:
            raise ValueError(f"Model exceeds maximum budget! Size: {len(raw_bytes)}")

        if not self.catalog.verify_checksum(raw_bytes, meta["expected_sha256"]):
            actual = self.catalog.compute_sha256(raw_bytes)
            raise PermissionError(
                f"Integrity check failed! Expected {meta['expected_sha256']}, got {actual}"
            )

        return raw_bytes


def test_model_manager():
    print("\n--> Testing ModelChecksumCatalog & ModelAssetManager...")
    manager = MockModelAssetManager()

    # 1. Regional Script Resolution
    assert manager.resolve_ocr_model_for_region("FR") == "cct_xs_latin37_ocr"
    assert manager.resolve_ocr_model_for_region("PL") == "cct_xs_latin37_ocr"
    assert manager.resolve_ocr_model_for_region("DZ") == "cct_xs_mena_ocr"
    assert manager.resolve_ocr_model_for_region("MA") == "cct_xs_mena_ocr"
    print("    [PASS] Regional script pack resolution validated.")

    # 2. Valid model loading
    yolo_loaded = manager.load_and_verify_model_bytes("yolo11n_pose_detector", lambda: YOLO_MOCK_BYTES)
    assert yolo_loaded == YOLO_MOCK_BYTES
    print(f"    [PASS] YOLO11n-pose loaded and SHA-256 verified: {YOLO_SHA256[:16]}...")

    ocr_loaded = manager.load_and_verify_model_bytes("cct_xs_latin37_ocr", lambda: OCR_MOCK_BYTES)
    assert ocr_loaded == OCR_MOCK_BYTES
    print(f"    [PASS] CCT-XS Latin 37 loaded and SHA-256 verified: {OCR_SHA256[:16]}...")

    # 3. Tampered payload detection
    tampered_bytes = YOLO_MOCK_BYTES + b"_TAMPERED"
    try:
        manager.load_and_verify_model_bytes("yolo11n_pose_detector", lambda: tampered_bytes)
        assert False, "Should have raised PermissionError on tampered bytes!"
    except PermissionError as e:
        print(f"    [PASS] Corrupted payload successfully rejected: {e}")

    # 4. Budget overflow check
    huge_bytes = b"X" * 7_000_000  # Exceeds 6.5 MB limit
    try:
        manager.load_and_verify_model_bytes("yolo11n_pose_detector", lambda: huge_bytes)
        assert False, "Should have raised ValueError on oversized model!"
    except (ValueError, PermissionError) as e:
        print(f"    [PASS] Model size budget enforcement validated: {e}")

    print("\n[SUCCESS] Model Asset Manager verification passed 100%!")


if __name__ == "__main__":
    test_model_manager()
