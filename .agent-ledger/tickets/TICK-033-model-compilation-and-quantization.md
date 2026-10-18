---
ticket_id: "TICK-033"
title: "Build Model Compilation, Mixed-Precision Quantization & ORT Factory"
phase: 3
subsystem: "Subsystem D"
status: "CLOSED"
assignee: "worker-model-compiler"
verification_command: ".venv/bin/python ml-platform/model_compiler/test_compiler.py"
commit_hash: "45cb039"
---

### Objective
Implement the Model Compilation Factory:
- `export_and_simplify_onnx.py`: Exports PyTorch/Keras models to simplified ONNX (opset 17).
- `quantize_mixed_precision.py`: Mixed-precision strategy (FP16 detector + INT8/FP16 OCR).
- `compile_to_ort.py`: Converts ONNX to `.ort` flatbuffer with baked offline graph optimizations.

### Acceptance Criteria
- [ ] Export script produces valid ONNX with input/output metadata.
- [ ] Quantization preserves FP16 coordinate regression precision for detector.
- [ ] `.ort` compilation logic prepares models for zero-overhead Android startup.
- [ ] `test_compiler.py`: Verifies export, quantization, and tensor shape contracts.
