"""
export_and_simplify_onnx.py
Exports trained models to ONNX and records their tensor contracts.

  Detector: an Ultralytics YOLO pose checkpoint (.pt) exported with embedded NMS, giving
            output0: Float32[1, max_det, 6 + 4 * 3] in letterboxed input-pixel coordinates.
  OCR:      fast-plate-ocr ships ONNX directly; this module only inspects and records its contract.

`describe_contract` reads the real graph, so the contract JSON can never drift from the model.
"""

import argparse
import json
import os
import shutil
from typing import Dict

import onnx

ARTIFACTS_MODELS_DIR = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "artifacts", "models"))

_ONNX_DTYPES = {
    onnx.TensorProto.FLOAT: "float32",
    onnx.TensorProto.FLOAT16: "float16",
    onnx.TensorProto.UINT8: "uint8",
    onnx.TensorProto.INT64: "int64",
}


def _tensor_info(value_info) -> Dict:
    dims = [d.dim_value if d.dim_value > 0 else (d.dim_param or -1) for d in value_info.type.tensor_type.shape.dim]
    return {
        "name": value_info.name,
        "dtype": _ONNX_DTYPES.get(value_info.type.tensor_type.elem_type, str(value_info.type.tensor_type.elem_type)),
        "shape": dims,
    }


def describe_contract(onnx_path: str) -> Dict:
    """Returns the graph's real inputs, outputs, opset and op types."""
    model = onnx.load(onnx_path)
    onnx.checker.check_model(model)
    initializer_names = {init.name for init in model.graph.initializer}
    return {
        "inputs": [_tensor_info(i) for i in model.graph.input if i.name not in initializer_names],
        "outputs": [_tensor_info(o) for o in model.graph.output],
        "opset": max(op.version for op in model.opset_import if op.domain in ("", "ai.onnx")),
        "op_types": sorted({n.op_type for n in model.graph.node}),
        "num_parameters": int(sum(_numel(init.dims) for init in model.graph.initializer)),
    }


def _numel(dims) -> int:
    n = 1
    for d in dims:
        n *= d
    return n


def export_yolo_pose_detector(checkpoint_path: str, output_path: str, imgsz: int = 384, opset: int = 17) -> str:
    """Exports a YOLO pose checkpoint to ONNX with NMS embedded in the graph."""
    from ultralytics import YOLO

    model = YOLO(checkpoint_path)
    exported = model.export(format="onnx", imgsz=imgsz, nms=True, simplify=True, opset=opset, dynamic=False)
    os.makedirs(os.path.dirname(output_path), exist_ok=True)
    shutil.copyfile(exported, output_path)

    contract = describe_contract(output_path)
    out_shape = contract["outputs"][0]["shape"]
    if len(out_shape) != 3 or out_shape[-1] != 18:
        raise ValueError(f"Expected NMS output [1, max_det, 18], got {out_shape}")
    return output_path


def main():
    parser = argparse.ArgumentParser(description="Export models to ONNX and print their contracts")
    sub = parser.add_subparsers(dest="command", required=True)

    det = sub.add_parser("detector", help="Export a YOLO pose checkpoint")
    det.add_argument("--checkpoint", required=True)
    det.add_argument("--output", default=os.path.join(ARTIFACTS_MODELS_DIR, "plate_detector_yolo11n_pose.onnx"))
    det.add_argument("--imgsz", type=int, default=384)

    desc = sub.add_parser("describe", help="Print the tensor contract of an ONNX model")
    desc.add_argument("onnx_path")

    args = parser.parse_args()
    if args.command == "detector":
        path = export_yolo_pose_detector(args.checkpoint, args.output, args.imgsz)
        print(json.dumps(describe_contract(path), indent=2))
    else:
        print(json.dumps(describe_contract(args.onnx_path), indent=2))


if __name__ == "__main__":
    main()
