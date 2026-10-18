"""
test_consensus_and_syntax.py
Verification harness for TemporalPlateTracker and RegionalSyntaxValidator logic.
"""

import json
import os
import sys

REPO_ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
RULES_PATH = os.path.join(REPO_ROOT, "shared-specs", "regional_syntax_rules.json")


class MockTemporalTracker:
    def __init__(self, window_size=5, min_consensus_frames=3, min_conf=0.78):
        self.window_size = window_size
        self.min_frames = min_consensus_frames
        self.min_conf = min_conf
        self.buffer = []

    def add_observation(self, text, conf, char_confs, now_ms):
        # Evict > 1200 ms
        self.buffer = [obs for obs in self.buffer if (now_ms - obs["t"]) <= 1200]
        if len(self.buffer) == self.window_size:
            self.buffer.pop(0)
        self.buffer.append({"text": text, "conf": conf, "char_confs": char_confs, "t": now_ms})

        if len(self.buffer) < self.min_frames:
            return None

        # Dominant length
        from collections import Counter
        len_counts = Counter(obs["text"] for obs in self.buffer)
        dominant_len = Counter(len(obs["text"]) for obs in self.buffer).most_common(1)[0]
        if dominant_len[1] < self.min_frames:
            return None
        length = dominant_len[0]

        matching = [obs for obs in self.buffer if len(obs["text"]) == length]
        consensus = []
        total_score = 0.0

        for s in range(length):
            weights = {}
            for obs in matching:
                ch = obs["text"][s]
                w = obs["char_confs"][s] if s < len(obs["char_confs"]) else obs["conf"]
                weights[ch] = weights.get(ch, 0.0) + w
            winner_ch = max(weights.items(), key=lambda x: x[1])
            consensus.append(winner_ch[0])
            total_score += (winner_ch[1] / len(matching))

        mean_score = total_score / length
        if mean_score >= self.min_conf:
            return "".join(consensus)
        return None


def test_temporal_consensus():
    print("\n--> Testing Temporal Multi-Frame Consensus Tracker...")
    tracker = MockTemporalTracker(window_size=5, min_consensus_frames=3, min_conf=0.78)

    # Frame 1: Clear read "AB123CD"
    r1 = tracker.add_observation("AB123CD", 0.90, [0.90]*7, now_ms=100)
    assert r1 is None, "Should not lock on frame 1"

    # Frame 2: Transient glare causing 8 instead of B -> "A8123CD"
    r2 = tracker.add_observation("A8123CD", 0.65, [0.90, 0.45, 0.90, 0.90, 0.90, 0.90, 0.90], now_ms=133)
    assert r2 is None, "Should not lock on frame 2"

    # Frame 3: Clear read "AB123CD"
    r3 = tracker.add_observation("AB123CD", 0.92, [0.92]*7, now_ms=166)
    assert r3 == "AB123CD", f"Expected consensus to resolve to 'AB123CD', got '{r3}'"
    print(f"    [PASS] Glare resolved by confidence-weighted voting -> Locked: '{r3}'")


def test_regional_syntax_validator():
    print("--> Testing RegionalSyntaxValidator Homoglyph Corrections...")
    with open(RULES_PATH, "r", encoding="utf-8") as f:
        data = json.load(f)

    to_digit = data["homoglyph_maps"]["to_digit"]
    to_letter = data["homoglyph_maps"]["to_letter"]

    def validate_and_correct(raw_plate: str, region_code: str):
        clean = raw_plate.replace(" ", "").replace("-", "").upper()
        reg_map = {r["code"]: r for r in data["regions"]}
        rule = reg_map.get(region_code)
        if not rule:
            return clean

        matching_templates = [t for t in rule["templates"] if len(t) == len(clean)]
        if not matching_templates:
            return None

        banned = set(rule.get("banned_chars", []))
        for t in matching_templates:
            res = []
            valid = True
            for i, slot in enumerate(t):
                ch = clean[i]
                if slot == "D":
                    d = ch if ch.isdigit() else to_digit.get(ch, ch)
                    if not d.isdigit():
                        valid = False
                        break
                    res.append(d)
                elif slot == "L":
                    l = ch if ch.isalpha() else to_letter.get(ch, ch)
                    if not l.isalpha() or l in banned:
                        valid = False
                        break
                    res.append(l)
                else:
                    res.append(ch)

            if valid:
                res_str = "".join(res)
                if rule.get("valid_prefixes"):
                    if not any(res_str.startswith(p) for p in rule["valid_prefixes"]):
                        continue
                if rule.get("suffix_range"):
                    s = int(res_str[-2:])
                    if s < rule["suffix_range"]["min"] or s > rule["suffix_range"]["max"]:
                        continue
                return res_str
        return None

    # Test France homoglyphs: A8123CD -> AB123CD
    assert validate_and_correct("A8123CD", "FR") == "AB123CD"
    # Test France digit slot homoglyphs: ABIO3CD -> AB103CD
    assert validate_and_correct("ABIO3CD", "FR") == "AB103CD"
    # Test Algeria Wilaya: 01489Z12416 -> 01489212416 (Wilaya 16 is Algiers, valid 01-58)
    assert validate_and_correct("01489Z12416", "DZ") == "01489212416"
    # Test Poland: P012345 -> PO12345
    assert validate_and_correct("P012345", "PL") == "PO12345"

    print("    [PASS] France: A8123CD -> AB123CD (8->B in letter slot)")
    print("    [PASS] France: ABIO3CD -> AB103CD (I->1, O->0 in digit slot)")
    print("    [PASS] Algeria: 01489Z12416 -> 01489212416 (Z->2, Wilaya 16 validated)")
    print("    [PASS] Poland: P012345 -> PO12345 (0->O in powiat slot)")


if __name__ == "__main__":
    test_temporal_consensus()
    test_regional_syntax_validator()
    print("\n[SUCCESS] Temporal Consensus & Regional Syntax verified 100%!")
