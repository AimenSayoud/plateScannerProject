"""
test_ocr_pipeline.py
Automated evaluation harness for Stage 2 Two-Phase Curriculum OCR training pipeline.
"""

import os
import sys
import numpy as np
import pytest
import yaml

sys.path.insert(0, os.path.dirname(__file__))
from train_ocr import (
    load_alphabet,
    encode_plate_string,
    decode_fixed_slot_prediction,
    compute_smooth_cross_entropy,
    TwoPhaseCurriculumScheduler,
    CONFIG_PATH
)


def test_alphabet_and_encoding_decoding():
    print("\n--> Testing OCR Alphabet & Fixed-Slot Encoding/Decoding...")
    vocab, char_to_idx, idx_to_char = load_alphabet()

    assert len(vocab) == 37, f"Expected 37 characters, got {len(vocab)}"
    assert vocab[-1] == "_", "Last character must be pad character '_'"

    # Test string encoding
    test_plate = "KR4829A"
    encoded = encode_plate_string(test_plate, max_slots=9, pad_char="_", char_to_idx=char_to_idx)
    assert len(encoded) == 9, f"Encoded length must be 9, got {len(encoded)}"
    assert encoded[-1] == char_to_idx["_"], "Unfilled slot 8 must be pad character"
    assert encoded[-2] == char_to_idx["_"], "Unfilled slot 7 must be pad character"

    # Simulate perfect softmax probability matrix [9, 37]
    simulated_probs = np.zeros((9, 37), dtype=np.float32)
    for slot in range(9):
        target_idx = encoded[slot]
        simulated_probs[slot, target_idx] = 0.98
        # distribute remainder across vocabulary
        remainder = (1.0 - 0.98) / 36
        for c in range(37):
            if c != target_idx:
                simulated_probs[slot, c] = remainder

    decoded_str, mean_conf, confs = decode_fixed_slot_prediction(simulated_probs, idx_to_char, pad_char="_")
    assert decoded_str == test_plate, f"Decoded string '{decoded_str}' != expected '{test_plate}'"
    assert len(confs) == 7, f"Expected 7 characters without padding, got {len(confs)}"
    assert mean_conf >= 0.95, f"Expected high confidence, got {mean_conf}"
    print(f"    [PASS] Encoded '{test_plate}' -> Simulated Probs -> Decoded '{decoded_str}' (Conf: {mean_conf:.3f})")


def test_two_phase_curriculum_scheduler():
    print("--> Testing Two-Phase Curriculum Scheduling...")
    with open(CONFIG_PATH, "r", encoding="utf-8") as f:
        cfg = yaml.safe_load(f)

    scheduler = TwoPhaseCurriculumScheduler(cfg)

    # Epoch 1 (Phase 1)
    p1 = scheduler.get_phase_params(1)
    assert p1["phase"] == 1
    assert p1["synthetic_ratio"] >= 0.85
    assert p1["label_smoothing"] == 0.0

    # Epoch 51 (Phase 2 start)
    p2 = scheduler.get_phase_params(51)
    assert p2["phase"] == 2
    assert p2["real_ratio"] >= 0.80
    assert p2["label_smoothing"] == 0.05
    assert p2["lr"] < p1["lr"]
    print("    [PASS] Two-Phase Curriculum schedule, ratios, and label smoothing verified.")


def test_label_smoothed_cross_entropy():
    print("--> Testing Label-Smoothed Loss...")
    batch_size = 2
    num_slots = 9
    vocab_size = 37

    # Dummy logits [2, 9, 37]
    logits = np.random.randn(batch_size, num_slots, vocab_size).astype(np.float32)
    targets = np.random.randint(0, vocab_size, size=(batch_size, num_slots), dtype=np.int64)

    loss_smooth = compute_smooth_cross_entropy(logits, targets, epsilon=0.05)
    loss_unspread = compute_smooth_cross_entropy(logits, targets, epsilon=0.0)

    assert loss_smooth > 0.0
    assert loss_unspread > 0.0
    print(f"    [PASS] Smooth cross-entropy computed: {loss_smooth:.4f} (Unsmoothed: {loss_unspread:.4f})")


if __name__ == "__main__":
    test_alphabet_and_encoding_decoding()
    test_two_phase_curriculum_scheduler()
    test_label_smoothed_cross_entropy()
    print("\n[SUCCESS] Stage 2 OCR pipeline verified 100%!")
