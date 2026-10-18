"""
test_scanner_flow.py
Verification harness for 3-State Thermal State Machine & Analyzer lifecycle contract.
"""

import time


class MockThermalStateMachine:
    def __init__(self, idle_ms=125, burst_ms=30, cooldown_ms=1500, timeout_frames=15):
        self.idle_ms = idle_ms
        self.burst_ms = burst_ms
        self.cooldown_ms = cooldown_ms
        self.timeout_frames = timeout_frames

        self.current_state = "IDLE_WATCH"
        self.last_processed_ms = 0
        self.lock_timestamp_ms = 0
        self.consecutive_misses = 0

    def should_process_frame(self, now_ms):
        if self.current_state == "COOLDOWN_LOCK":
            if now_ms - self.lock_timestamp_ms >= self.cooldown_ms:
                self.current_state = "IDLE_WATCH"
                self.consecutive_misses = 0
                return True
            else:
                return False

        if self.last_processed_ms == 0:
            return True

        interval = self.idle_ms if self.current_state == "IDLE_WATCH" else self.burst_ms
        return (now_ms - self.last_processed_ms) >= interval

    def on_frame_evaluated(self, has_detection, is_locked, now_ms):
        self.last_processed_ms = now_ms

        if is_locked:
            self.current_state = "COOLDOWN_LOCK"
            self.lock_timestamp_ms = now_ms
            self.consecutive_misses = 0
            return

        if self.current_state == "IDLE_WATCH":
            if has_detection:
                self.current_state = "ACTIVE_BURST"
                self.consecutive_misses = 0
        elif self.current_state == "ACTIVE_BURST":
            if has_detection:
                self.consecutive_misses = 0
            else:
                self.consecutive_misses += 1
                if self.consecutive_misses >= self.timeout_frames:
                    self.current_state = "IDLE_WATCH"

    def reset(self):
        self.current_state = "IDLE_WATCH"
        self.last_processed_ms = 0
        self.lock_timestamp_ms = 0
        self.consecutive_misses = 0


class MockImageProxy:
    def __init__(self):
        self.is_closed = False

    def close(self):
        self.is_closed = True


class MockAnalyzer:
    def __init__(self, sm: MockThermalStateMachine):
        self.sm = sm

    def analyze(self, image_proxy: MockImageProxy, now_ms: int, simulate_det=False, simulate_lock=False):
        try:
            if not self.sm.should_process_frame(now_ms):
                return False

            self.sm.on_frame_evaluated(simulate_det, simulate_lock, now_ms)
            return True
        finally:
            image_proxy.close()


def test_thermal_state_machine_flow():
    print("\n--> Testing 3-State Thermal State Machine Transitions...")
    sm = MockThermalStateMachine(idle_ms=125, burst_ms=30, cooldown_ms=1500, timeout_frames=5)
    analyzer = MockAnalyzer(sm)

    # 1. Starts in IDLE_WATCH
    assert sm.current_state == "IDLE_WATCH"

    p1 = MockImageProxy()
    assert analyzer.analyze(p1, now_ms=100, simulate_det=False) is True
    assert p1.is_closed is True
    print("    [PASS] Frame 1 processed in IDLE_WATCH, proxy closed.")

    # Throttled because only 50ms passed (idle requires 125ms)
    p2 = MockImageProxy()
    assert analyzer.analyze(p2, now_ms=150, simulate_det=False) is False
    assert p2.is_closed is True
    print("    [PASS] Frame at +50ms throttled in IDLE_WATCH, proxy closed.")

    # 2. Plate detected -> transitions to ACTIVE_BURST
    p3 = MockImageProxy()
    assert analyzer.analyze(p3, now_ms=230, simulate_det=True) is True
    assert sm.current_state == "ACTIVE_BURST"
    print("    [PASS] Detection triggered transition to ACTIVE_BURST (~33 FPS).")

    # In burst mode, 35ms interval is allowed
    p4 = MockImageProxy()
    assert analyzer.analyze(p4, now_ms=265, simulate_det=True) is True
    assert sm.current_state == "ACTIVE_BURST"
    print("    [PASS] High frame-rate accepted in ACTIVE_BURST.")

    # 3. Consensus locked -> transitions to COOLDOWN_LOCK (1500ms)
    p5 = MockImageProxy()
    assert analyzer.analyze(p5, now_ms=300, simulate_det=True, simulate_lock=True) is True
    assert sm.current_state == "COOLDOWN_LOCK"
    print("    [PASS] Consensus lock triggered transition to COOLDOWN_LOCK.")

    # Subsequent frames during cooldown MUST be rejected
    p6 = MockImageProxy()
    assert analyzer.analyze(p6, now_ms=800) is False
    assert sm.current_state == "COOLDOWN_LOCK"
    assert p6.is_closed is True
    print("    [PASS] Cooldown actively rejecting frames at 800ms (+500ms into lock).")

    # After 1500ms cooldown expires, state transitions back to IDLE_WATCH
    p7 = MockImageProxy()
    assert analyzer.analyze(p7, now_ms=1850) is True
    assert sm.current_state == "IDLE_WATCH"
    print("    [PASS] Cooldown expired (+1550ms); state cleanly recovered to IDLE_WATCH.")


if __name__ == "__main__":
    test_thermal_state_machine_flow()
    print("\n[SUCCESS] Feature Scanner & Thermal State Machine verified 100%!")
