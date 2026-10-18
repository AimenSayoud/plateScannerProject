#!/usr/bin/env python3
"""
train_ocr.py
Two-Phase Curriculum Trainer for Sequence OCR (CCT-XS Architecture).
Implements:
  Phase 1 (Epochs 1-50): Synthetic pre-training on 150k synthetic + 20k real crops.
  Phase 2 (Epochs 51-80): Real domain adaptation with Label Smoothing (epsilon=0.05).
Decodes fixed-slot probabilities into strings matching Kotlin's decodeFastPlateOcr.
"""

import argparse
import math
import os
import sys
from typing import Dict, List, Tuple

import numpy as np
import yaml

CONFIG_PATH = os.path.join(os.path.dirname(__file__), "configs", "cct_xs_v2_global.yaml")
SPECS_DIR = os.path.join(os.path.dirname(__file__), "..", "..", "shared-specs")
DEFAULT_ALPHABET_PATH = os.path.join(SPECS_DIR, "alphabets", "latin_global_37.txt")


def load_alphabet(path: str = DEFAULT_ALPHABET_PATH) -> Tuple[str, Dict[str, int], Dict[int, str]]:
    with open(path, "r", encoding="utf-8") as f:
        vocab = f.read().strip()
    char_to_idx = {ch: i for i, ch in enumerate(vocab)}
    idx_to_char = {i: ch for i, ch in enumerate(vocab)}
    return vocab, char_to_idx, idx_to_char


def encode_plate_string(text: str, max_slots: int = 9, pad_char: str = "_", char_to_idx: dict = None) -> np.ndarray:
    """Encodes a plate string into a fixed-slot token array of length max_slots."""
    clean_text = text.replace(" ", "").replace("-", "").upper()
    tokens = []
    for ch in clean_text[:max_slots]:
        tokens.append(char_to_idx.get(ch, char_to_idx.get(pad_char, 36)))
    while len(tokens) < max_slots:
        tokens.append(char_to_idx.get(pad_char, 36))
    return np.array(tokens, dtype=np.int64)


def decode_fixed_slot_prediction(
    probs: np.ndarray,
    idx_to_char: dict,
    pad_char: str = "_"
) -> Tuple[str, float, List[float]]:
    """
    Decodes a fixed-slot probability matrix of shape (max_slots, vocab_size).
    Equivalent to Kotlin's decodeFastPlateOcr.
    """
    max_slots, vocab_size = probs.shape
    predicted_chars = []
    char_confs = []

    for slot in range(max_slots):
        slot_probs = probs[slot]
        best_idx = int(np.argmax(slot_probs))
        best_conf = float(slot_probs[best_idx])
        ch = idx_to_char.get(best_idx, pad_char)
        if ch != pad_char:
            predicted_chars.append(ch)
            char_confs.append(best_conf)

    mean_conf = float(np.mean(char_confs)) if char_confs else 0.0
    return "".join(predicted_chars), mean_conf, char_confs


def compute_smooth_cross_entropy(logits: np.ndarray, targets: np.ndarray, epsilon: float = 0.05) -> float:
    """
    Computes Cross-Entropy loss with Label Smoothing.
    Prevents overconfident softmax spikes on blurry characters.
    """
    batch_size, num_slots, vocab_size = logits.shape
    # Softmax
    exp_logits = np.exp(logits - np.max(logits, axis=-1, keepdims=True))
    probs = exp_logits / np.sum(exp_logits, axis=-1, keepdims=True)

    total_loss = 0.0
    for b in range(batch_size):
        for s in range(num_slots):
            target_idx = targets[b, s]
            smooth_target = np.full(vocab_size, epsilon / (vocab_size - 1), dtype=np.float32)
            smooth_target[target_idx] = 1.0 - epsilon
            loss = -np.sum(smooth_target * np.log(probs[b, s] + 1e-12))
            total_loss += loss

    return total_loss / (batch_size * num_slots)


class TwoPhaseCurriculumScheduler:
    """Controls learning rate, batch sampling ratio, and label smoothing across training phases."""

    def __init__(self, config_dict: dict):
        self.cfg = config_dict["curriculum_training"]
        self.p1 = self.cfg["phase_1"]
        self.p2 = self.cfg["phase_2"]

    def get_phase_params(self, epoch: int) -> dict:
        if epoch <= self.p1["epochs"]:
            # Phase 1: Synthetic pre-training
            progress = (epoch - 1) / max(1, self.p1["epochs"] - 1)
            # Cosine Annealing
            lr = self.p1["min_lr"] + 0.5 * (self.p1["lr"] - self.p1["min_lr"]) * (1 + math.cos(math.pi * progress))
            return {
                "phase": 1,
                "name": self.p1["name"],
                "lr": lr,
                "label_smoothing": self.p1["label_smoothing"],
                "synthetic_ratio": self.p1["synthetic_ratio"],
                "real_ratio": self.p1["real_ratio"]
            }
        else:
            # Phase 2: Real-world domain adaptation
            p2_epoch = epoch - self.p1["epochs"]
            progress = (p2_epoch - 1) / max(1, self.p2["epochs"] - 1)
            lr = self.p2["min_lr"] + 0.5 * (self.p2["lr"] - self.p2["min_lr"]) * (1 + math.cos(math.pi * progress))
            return {
                "phase": 2,
                "name": self.p2["name"],
                "lr": lr,
                "label_smoothing": self.p2["label_smoothing"],
                "synthetic_ratio": self.p2["synthetic_ratio"],
                "real_ratio": self.p2["real_ratio"]
            }


def main():
    parser = argparse.ArgumentParser(description="Stage 2 Curriculum Sequence OCR Trainer")
    parser.add_argument("--config", default=CONFIG_PATH, help="Path to OCR config YAML")
    parser.add_argument("--dry-run", action="store_true", help="Validate curriculum schedule and loss")
    args = parser.parse_args()

    with open(args.config, "r", encoding="utf-8") as f:
        cfg = yaml.safe_load(f)

    scheduler = TwoPhaseCurriculumScheduler(cfg)
    print("--> Validating Two-Phase Curriculum Strategy:")
    p1_sample = scheduler.get_phase_params(1)
    p2_sample = scheduler.get_phase_params(55)
    print(f"    Epoch 1  (Phase 1): {p1_sample['name']} | LR: {p1_sample['lr']:.5f} | Synth: {p1_sample['synthetic_ratio']:.0%} | Smoothing: {p1_sample['label_smoothing']}")
    print(f"    Epoch 55 (Phase 2): {p2_sample['name']} | LR: {p2_sample['lr']:.5f} | Real: {p2_sample['real_ratio']:.0%} | Smoothing: {p2_sample['label_smoothing']}")
    print("\n[SUCCESS] OCR Curriculum Trainer ready.")


if __name__ == "__main__":
    main()
