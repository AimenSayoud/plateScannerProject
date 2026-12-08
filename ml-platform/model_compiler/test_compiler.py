"""Real conversions on the shipped OCR model: no placeholders, outputs compared numerically."""

import os

import numpy as np
import onnxruntime as ort
import pytest

from model_compiler.export_and_simplify_onnx import describe_contract
from model_compiler.quantize_mixed_precision import audit_model_weight_budget, quantize_ocr_dynamic_int8

MODELS = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "artifacts", "models")
OCR_FP32 = os.path.join(MODELS, "plate_ocr_dz.onnx")

pytestmark = pytest.mark.skipif(
    not os.path.exists(OCR_FP32),
    reason="Trained ONNX weights are withheld from the public repo pending dataset licence confirmation",
)


def _run(path, x):
    return ort.InferenceSession(path, providers=["CPUExecutionProvider"]).run(["plate"], {"input": x})[0]


@pytest.fixture(scope="module")
def sample():
    return np.random.default_rng(0).integers(0, 255, (1, 64, 192, 3), dtype=np.uint8)


def test_describe_contract_reads_real_graph():
    c = describe_contract(OCR_FP32)
    assert c["inputs"][0]["shape"][1:] == [64, 192, 3]
    assert {o["name"] for o in c["outputs"]} == {"plate"}
    assert c["num_parameters"] > 100_000


def test_int8_quantization_shrinks_and_stays_close(tmp_path, sample):
    out = str(tmp_path / "ocr_int8.onnx")
    quantize_ocr_dynamic_int8(OCR_FP32, out)
    assert os.path.getsize(out) < 0.5 * os.path.getsize(OCR_FP32)
    fp32, int8 = _run(OCR_FP32, sample), _run(out, sample)
    assert int8.shape == fp32.shape
    assert np.abs(int8 - fp32).max() < 0.2  # probabilities; accuracy is measured by eval_ocr.py


def test_weight_budget_fails_when_exceeded():
    with pytest.raises(ValueError):
        audit_model_weight_budget({"ocr": OCR_FP32}, max_total_mb=1.0)
    with pytest.raises(FileNotFoundError):
        audit_model_weight_budget({"missing": "/nonexistent.onnx"})
