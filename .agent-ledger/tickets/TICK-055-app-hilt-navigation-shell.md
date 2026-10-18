---
ticket_id: "TICK-055"
title: "Wire Multi-Module Gradle, Hilt DI Container & Compose App Shell"
phase: 5
subsystem: "Subsystem J"
status: "CLOSED"
assignee: "worker-app-shell"
verification_command: ".venv/bin/python android-client/test_app_architecture.py"
commit_hash: "32d4412"
---

### Objective
Implement `:app` shell and wire all modules together:
- `build.gradle.kts` configuration for each module (`:core-model-manager`, `:core-database`, `:feature-scanner`, `:feature-history`, `:feature-settings`, `:app`).
- `AlprApplication.kt`: Application class annotated with `@HiltAndroidApp`.
- `AppModule.kt`: Dagger Hilt dependency injection module providing Database, Preferences, ModelManager, and PipelineCoordinator singleton instances.
- `MainActivity.kt` and `AppNavigation.kt`: Jetpack Compose navigation shell hosting BottomNavigationBar and routing between Scanner, History, and Settings.
- AndroidManifest.xml files with Camera and Storage permissions.

### Acceptance Criteria
- [ ] Multi-module build.gradle.kts scripts properly depend on respective modules.
- [ ] Hilt AppModule provides all necessary bindings with proper scoping.
- [ ] Compose NavHost routes correctly between all three primary feature destinations.
- [ ] Architecture validation harness passes.
