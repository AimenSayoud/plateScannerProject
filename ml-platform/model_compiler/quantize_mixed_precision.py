"""
quantize_mixed_precision.py
Mixed-precision quantization for Android deployment.
  Stage 1 detector -> FP16 weights with FP32 inputs/outputs (keeps keypoint regression precise).
  Stage 2 OCR      -> dynamic INT8 weight quantization (classification logits tolerate it).
Each conversion produces a real, re-loadable ONNX model. Accuracy deltas are measured separately
by the golden parity gate; this module only converts and enforces the size budget.
"""

import argparse
import os

import onnx

ARTIFACTS_MODELS_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "artifacts", "models"))


def quantize_detector_fp16(input_onnx_path: str, output_onnx_path: str) -> str:
    """
    Converts float32 initializers and ops to float16, keeping float32 graph inputs/outputs.
    Only the network itself (Ultralytics names its nodes /model/...) is converted; the embedded
    NMS tail and Resize stay float32. Converting those, or keeping the graph's stale value_info,
    makes the converter emit Casts whose types contradict their inputs, and ONNX Runtime refuses
    to load the model. All weights live in /model/, so the size is still roughly halved.
    """
    from onnxconverter_common import float16

    model = onnx.load(input_onnx_path)
    model.graph.ClearField("value_info")
    block_ops = list(float16.DEFAULT_OP_BLOCK_LIST) + ["Resize"]
    block_nodes = [n.name for n in model.graph.node if not n.name.startswith("/model/")]
    model_fp16 = float16.convert_float_to_float16(
        model, keep_io_types=True, op_block_list=block_ops, node_block_list=block_nodes
    )
    onnx.checker.check_model(model_fp16)
    onnx.save(model_fp16, output_onnx_path)
    return output_onnx_path


def quantize_ocr_dynamic_int8(input_onnx_path: str, output_onnx_path: str) -> str:
    """Applies ONNX Runtime dynamic INT8 weight quantization."""
    from onnxruntime.quantization import QuantType, quantize_dynamic

    quantize_dynamic(input_onnx_path, output_onnx_path, weight_type=QuantType.QUInt8)
    onnx.checker.check_model(onnx.load(output_onnx_path))
    return output_onnx_path


def audit_model_weight_budget(models: dict, max_total_mb: float = 8.0) -> float:
    """Fails if any model is missing or the combined size exceeds the budget. Returns total MB."""
    total_bytes = 0
    print("\n--> Auditing model weight budget:")
    for name, path in models.items():
        if not os.path.exists(path):
            raise FileNotFoundError(f"{name} missing: {path}")
        size_bytes = os.path.getsize(path)
        total_bytes += size_bytes
        print(f"    {name:<30}: {size_bytes / (1024 * 1024):.2f} MB ({path})")

    total_mb = total_bytes / (1024 * 1024)
    print(f"    Total: {total_mb:.2f} MB (budget <= {max_total_mb} MB)")
    if total_mb > max_total_mb:
        raise ValueError(f"Model size {total_mb:.2f} MB exceeds budget {max_total_mb} MB")
    return total_mb


def main():
    parser = argparse.ArgumentParser(description="Mixed-precision quantization")
    parser.add_argument("--detector", required=True, help="FP32 detector ONNX")
    parser.add_argument("--ocr", required=True, help="FP32 OCR ONNX")
    parser.add_argument("--out-dir", default=ARTIFACTS_MODELS_DIR)
    parser.add_argument("--max-total-mb", type=float, default=8.0)
    args = parser.parse_args()

    det_fp16 = os.path.join(args.out_dir, os.path.splitext(os.path.basename(args.detector))[0] + "_fp16.onnx")
    ocr_int8 = os.path.join(args.out_dir, os.path.splitext(os.path.basename(args.ocr))[0] + "_int8.onnx")

    quantize_detector_fp16(args.detector, det_fp16)
    print(f"[OK] Detector FP16: {det_fp16}")
    quantize_ocr_dynamic_int8(args.ocr, ocr_int8)
    print(f"[OK] OCR dynamic INT8: {ocr_int8}")

    audit_model_weight_budget({"Detector (FP16)": det_fp16, "OCR (INT8)": ocr_int8}, args.max_total_mb)


if __name__ == "__main__":
    main()
