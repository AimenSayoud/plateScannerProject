---
ticket_id: "TICK-045"
title: "Implement Temporal Multi-Frame Tracker & Regional Syntax Validator"
phase: 4
subsystem: "Subsystem F"
status: "CLOSED"
assignee: "worker-android-consensus"
verification_command: ".venv/bin/python android-client/core-alpr-engine/test_consensus_and_syntax.py"
commit_hash: "e99a06c"
---

### Objective
Implement Stage 5 inside `:core-alpr-engine`:
1. `TemporalPlateTracker.kt`:
   - 5-frame sliding window ring buffer.
   - Stale reading eviction (> 1,200 ms TTL).
   - Dominant string length clustering (requiring >= 3 matching frames).
   - Confidence-weighted slot voting: $\text{Score}(c) = \sum_{obs} \text{conf}(c)$.
2. `RegionalSyntaxValidator.kt`:
   - Reads `regional_syntax_rules.json`.
   - Template matching and deterministic bidirectional homoglyph substitution.
   - Country-specific rules (Algeria 100% digits & Wilaya 01-58, French SIV, Poland prefixes, UK suffixes).

### Acceptance Criteria
- [ ] Ring buffer tracks multi-frame video stream observations.
- [ ] Weighted voting resolves transient motion blur / glare.
- [ ] Homoglyph corrections eliminate up to 90% of character confusion.
- [ ] Verification harness verifies multi-frame consensus and syntax validation.
