---
ticket_id: "TICK-054"
title: "Implement Scan History, CSV/JSON Export & Active Learning Collector"
phase: 5
subsystem: "Subsystem I"
status: "CLOSED"
assignee: "worker-history-settings"
verification_command: ".venv/bin/python android-client/feature-history/test_history_and_settings.py"
commit_hash: "2023057"
---

### Objective
Implement `:feature-history` and `:feature-settings` modules:
- `HistoryViewModel.kt` & `HistoryScreen.kt`: Jetpack Compose scan log with filtering, thumbnail display, and deletion.
- `ExportHelper.kt`: Offline CSV and JSON export formatting with RFC 4180 escaping for external audits.
- `ActiveLearningCollector.kt`: Automatic offline hard-case harvester intercepting ambiguous predictions ($0.45 \le \text{confidence} < 0.72$), saving crops and JSON metadata for future active learning retraining.
- `SettingsViewModel.kt` & `SettingsScreen.kt`: UI for regional syntax selection, performance mode, and data clearing.

### Acceptance Criteria
- [ ] History list rendering and search query filtering.
- [ ] CSV and JSON export formatting adheres to standard specifications.
- [ ] Active learning collector precisely gates $0.45 \le \text{conf} < 0.72$.
- [ ] Verification test suite passes.
