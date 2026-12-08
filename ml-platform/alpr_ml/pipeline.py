"""
pipeline.py
Python reference implementation of the on-device pipeline (single frame, no temporal voting):
  letterbox -> detector -> un-letterbox corners -> rectify to OCR size -> OCR -> decode -> validate.
It mirrors AlprPipelineCoordinator step for step and produces the golden expected outputs.
"""

import json
import os
from dataclasses import dataclass, field
from typing import Optional

import cv2
import numpy as np
import onnxruntime as ort

from .preprocess import STILL_MULTI_MARGINS, expand_quad, letterbox, rectify, to_nchw_float
from .syntax import PlateSyntax


@dataclass
class Detection:
    score: float
    corners: np.ndarray            # (4, 2) source pixels [TL, TR, BR, BL]


@dataclass
class OcrResult:
    text: str
    char_confidences: list = field(default_factory=list)

    @property
    def mean_confidence(self) -> float:
        return float(np.mean(self.char_confidences)) if self.char_confidences else 0.0


def decode_fixed_slot(probs: np.ndarray, alphabet: str, pad_char: str) -> OcrResult:
    """probs: [slots, vocab] softmax. Same as Kotlin decodeFixedSlot."""
    idx = probs.argmax(axis=-1)
    chars, confs = [], []
    for slot, i in enumerate(idx):
        if alphabet[i] != pad_char:
            chars.append(alphabet[i])
            confs.append(float(probs[slot, i]))
    return OcrResult("".join(chars), confs)


class Detector:
    def __init__(self, onnx_path: str, contract: dict):
        self.session = ort.InferenceSession(onnx_path, providers=["CPUExecutionProvider"])
        self.c = contract

    def preprocess(self, image_rgb: np.ndarray):
        boxed, transform = letterbox(image_rgb, self.c["input_size"], self.c["pad_value"])
        return to_nchw_float(boxed), transform

    def detect(self, image_rgb: np.ndarray, min_confidence: float = 0.45) -> Optional[Detection]:
        tensor, t = self.preprocess(image_rgb)
        rows = self.session.run(None, {self.c["input_name"]: tensor})[0][0]
        best = int(np.argmax(rows[:, 4]))
        if rows[best, 4] < min_confidence:
            return None
        kpts = rows[best, 6:6 + 3 * self.c["num_keypoints"]].reshape(-1, 3)[:, :2]
        return Detection(float(rows[best, 4]), t.to_source(kpts).astype(np.float32))


class Recognizer:
    def __init__(self, onnx_path: str, contract: dict):
        self.session = ort.InferenceSession(onnx_path, providers=["CPUExecutionProvider"])
        self.c = contract

    def preprocess(self, crop_rgb: np.ndarray) -> np.ndarray:
        img = cv2.resize(crop_rgb, (self.c["width"], self.c["height"]), interpolation=cv2.INTER_LINEAR)
        if self.c["channels"] == 1:
            img = cv2.cvtColor(img, cv2.COLOR_RGB2GRAY)[..., None]
        if self.c["dtype"] != "UINT8":
            raise NotImplementedError("float OCR inputs are not used by the current model")
        return img[None].astype(np.uint8)

    def probabilities(self, crop_rgb: np.ndarray) -> np.ndarray:
        out = self.session.run([self.c["output_name"]], {self.c["input_name"]: self.preprocess(crop_rgb)})[0]
        return out.reshape(self.c["max_slots"], len(self.c["alphabet"]))

    def recognize(self, crop_rgb: np.ndarray) -> OcrResult:
        return decode_fixed_slot(self.probabilities(crop_rgb), self.c["alphabet"], self.c["pad_char"])


@dataclass
class FrameResult:
    detection: Detection
    raw_text: str
    ocr_confidence: float
    validated: Optional[str]


class ReferencePipeline:
    def __init__(self, models_dir: str, syntax: Optional[PlateSyntax] = None):
        with open(os.path.join(models_dir, "manifest.json")) as f:
            manifest = json.load(f)
        det, ocr = manifest["models"]["detector"], manifest["models"]["ocr"]
        self.detector = Detector(os.path.join(models_dir, det["file"]), det["contract"])
        self.recognizer = Recognizer(os.path.join(models_dir, ocr["file"]), ocr["contract"])
        self.syntax = syntax or PlateSyntax.load()

    def process(self, image_rgb: np.ndarray, region: str, min_confidence: float = 0.45) -> Optional[FrameResult]:
        det = self.detector.detect(image_rgb, min_confidence)
        if det is None:
            return None
        c = self.recognizer.c
        padded_corners = expand_quad(det.corners)
        crop = rectify(image_rgb, padded_corners, c["width"], c["height"])
        ocr = self.recognizer.recognize(crop)
        return FrameResult(det, ocr.text, ocr.mean_confidence, self.syntax.validate_and_correct(ocr.text, region))

    def process_multi_margin(
        self,
        image_rgb: np.ndarray,
        region: str,
        min_confidence: float = 0.45,
        expansions=STILL_MULTI_MARGINS,
    ) -> Optional[FrameResult]:
        """
        Single-detector, multi-margin still-photo pass mirroring Kotlin analyzeStillMultiMargin.
        Evaluates OCR across horizontal expansions (0%, +8%, +16%, +24%) and selects the highest-
        confidence validated reading, updating detection.corners to the winning margin.
        """
        det = self.detector.detect(image_rgb, min_confidence)
        if det is None:
            return None
        c = self.recognizer.c
        best: Optional[FrameResult] = None
        for w_exp, h_exp in expansions:
            cand_corners = expand_quad(det.corners, w_exp, h_exp)
            crop = rectify(image_rgb, cand_corners, c["width"], c["height"])
            ocr = self.recognizer.recognize(crop)
            validated = self.syntax.validate_and_correct(ocr.text, region)
            cand = FrameResult(Detection(det.score, cand_corners), ocr.text, ocr.mean_confidence, validated)
            if best is None or _is_better_margin_candidate(cand, best):
                best = cand
        return best


def _is_better_margin_candidate(cand: FrameResult, best: FrameResult) -> bool:
    cand_valid = cand.validated is not None
    best_valid = best.validated is not None
    if cand_valid != best_valid:
        return cand_valid
    cand_key = cand.validated if cand_valid else cand.raw_text
    best_key = best.validated if best_valid else best.raw_text
    if cand_key == best_key:
        return cand.ocr_confidence > best.ocr_confidence + 0.01
    return cand.ocr_confidence > best.ocr_confidence
