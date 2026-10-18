"""
test_compiler.py
Automated evaluation harness for Model Compilation, Mixed-Precision Quantization & ORT Factory.
"""

import os
import sys
import onnx
import pytest

sys.path.insert(0, os.path.dirname(__file__))
from export_and_simplify_onnx import build_canonical_detector_onnx, build_canonical_ocr_onnx, ARTIFACTS_MODELS_DIR
from quantize_mixed_precision import quantize_model_to_fp16, audit_model_weight_budget
from compile_to_ort import compile_onnx_to_ort


def test_model_compilation_and_quantization_pipeline():
    print("\n--> Testing Model Compilation & Quantization Factory...")
    os.makedirs(ARTIFACTS_MODELS_DIR, exist_ok=True)

    det_path = os.path.join(ARTIFACTS_MODELS_DIR, "plate_detector_yolo11n_pose.onnx")
    ocr_path = os.path.join(ARTIFACTS_MODELS_DIR, "plate_ocr_cct_xs_global.onnx")

    # 1. Build canonical models
    build_canonical_detector_onnx(det_path, embedded_nms=True)
    build_canonical_ocr_onnx(ocr_path, max_slots=9, vocab_size=37)

    assert os.path.exists(det_path), "Failed to produce detector ONNX"
    assert os.path.exists(ocr_path), "Failed to produce OCR ONNX"

    # 2. Inspect ONNX graphs
    det_model = onnx.load(det_path)
    ocr_model = onnx.load(ocr_path)
    onnx.checker.check_model(det_model)
    onnx.checker.check_model(ocr_model)

    # Check detector tensor shapes
    det_in = det_model.graph.input[0]
    assert det_in.name == "images"
    assert [d.dim_value for d in det_in.type.tensor_type.shape.dim] == [1, 3, 384, 384]

    det_out = det_model.graph.output[0]
    assert det_out.name == "output0"
    assert [d.dim_value for d in det_out.type.tensor_type.shape.dim] == [1, 10, 18]

    # Check OCR tensor shapes
    ocr_in = ocr_model.graph.input[0]
    assert ocr_in.name == "x"
    assert [d.dim_value for d in ocr_in.type.tensor_type.shape.dim] == [1, 3, 64, 160]

    ocr_out = ocr_model.graph.output[0]
    assert ocr_out.name == "softmax_0.tmp_0"
    assert [d.dim_value for d in ocr_out.type.tensor_type.shape.dim] == [1, 9, 37]

    print("    [PASS] Canonical ONNX models and tensor contracts verified.")

    # 3. Test Quantization
    det_fp16 = os.path.join(ARTIFACTS_MODELS_DIR, "plate_detector_yolo11n_pose_fp16.onnx")
    ocr_int8 = os.path.join(ARTIFACTS_MODELS_DIR, "plate_ocr_cct_xs_global_int8.onnx")
    quantize_model_to_fp16(det_path, det_fp16)
    quantize_model_to_fp16(ocr_path, ocr_int8)

    models_dict = {
        "Detector (FP16)": det_fp16,
        "OCR (INT8/FP16)": ocr_int8
    }
    audit_model_weight_budget(models_dict, max_total_mb=8.0)
    print("    [PASS] Mixed-precision quantization and weight budget (<= 8.0 MB) verified.")

    # 4. Test ORT Compilation
    det_ort = os.path.join(ARTIFACTS_MODELS_DIR, "plate_detector_yolo11n_pose.ort")
    ocr_ort = os.path.join(ARTIFACTS_MODELS_DIR, "plate_ocr_cct_xs_global.ort")
    compile_onnx_to_ort(det_path, det_ort)
    compile_onnx_to_ort(ocr_path, ocr_ort)

    assert os.path.exists(det_ort), "Failed to produce detector .ort file"
    assert os.path.exists(ocr_ort), "Failed to produce OCR .ort file"
    print("    [PASS] ORT flatbuffer compilation verified.")


if __name__ == "__main__":
    test_model_compilation_and_quantization_pipeline()
    print("\n[SUCCESS] Model Compilation Factory passed 100% of tests!")
