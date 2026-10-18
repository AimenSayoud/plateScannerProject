---
ticket_id: "TICK-052"
title: "Implement Room Database, Scan Record DAO and DataStore Preferences"
phase: 5
subsystem: "Subsystem G"
status: "CLOSED"
assignee: "worker-database"
verification_command: ".venv/bin/python android-client/core-database/test_database_and_preferences.py"
commit_hash: "70e1119"
---

### Objective
Implement `:core-database` module:
- `ScanRecordEntity.kt`: Room entity storing plateNumber, regionCode, confidence, cropImagePath, lat/lon, timestamp.
- `ScanHistoryDao.kt`: DAO with Coroutines `Flow` queries, pagination, search filtering, and deletion.
- `AlprDatabase.kt`: Abstract RoomDatabase declaration with version migration hooks.
- `UserPreferencesRepository.kt`: Jetpack DataStore preferences (selectedRegion, performanceProfile, activeLearningEnabled).

### Acceptance Criteria
- [ ] Room entity schema matches architecture specification.
- [ ] Reactive Flow DAO interfaces defined with search and deletion queries.
- [ ] DataStore preferences manager with typed getters/setters.
- [ ] Verification test suite passes.
