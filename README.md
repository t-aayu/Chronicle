# Chronicle — Officer's Journal

A private, offline-first, lifetime Android journaling application designed to preserve personal experiences, professional reflections, lessons, decisions, photographs, audio recordings, and memories across decades.

## Current Status
- **Current Phase:** Phase 4 (`v0.4.0-phase4`) — Implementation Complete, Physical-Device Verification Pending (`57/57` JVM + `15/15` emulator instrumented tests passed on `nexus_test` AVD API 34)
- **Application ID:** `com.chronicle.journal`
- **Implementation Status:** Encrypted Room v6 (`MIGRATION_1_2` through `MIGRATION_5_6`) + SQLCipher, Keystore key wrapping, dual-mode Rich-Text/Markdown editor, entry types, templates, autosave, backdating, themes, revisions, tags/categories, archive/trash, chapters/covers/collections/spaces, encrypted photos/documents/voice recording/Media3 playback/bookmarks, Share Sheet, Whisper ONNX transcription, foreground location, Daily/Weekly/Monthly/Annual/Professional reflections, Lessons Library & extraction, Decision Journal & scheduled reviews, Future Letters & privacy-safe WorkManager reminders, chronological timeline & calendar browsing, milestone timeline, On This Day & random memory resurfacing with opt-out, encrypted FTS4 offline search (`chronicle_search_fts`) & multi-dimensional filters, writing activity heatmap, streaks & chapter/tag analytics, and portable `.chronicle` backup/recovery. No Phase 5–7 features implemented.

## Supported Android Version
- **Approved `minSdk`:** Android 10 (API 29) (`OD-011`)
- **`compileSdk` / `targetSdk`:** API 36 (AGP 9.0.1 stable baseline)

## Technology Stack
- **Language:** Kotlin 2.3.20
- **UI:** Jetpack Compose + Material 3 (Compose BOM 2026.03.01)
- **Navigation:** AndroidX Navigation 3 (`androidx.navigation3:1.0.1`, `ADR-019`)
- **Build:** Gradle 9.1.0 + Android Gradle Plugin 9.0.1 (Kotlin DSL + Version Catalog `gradle/libs.versions.toml`)
- **Foundational Dependencies:** Room + SQLCipher (`sqlcipher-android`), Jetpack DataStore, WorkManager, AndroidX Biometric, CommonMark, `kotlinx-serialization-json`.

## Privacy & Architecture Philosophy
- **Offline-first & Account-free:** No mandatory internet connection or cloud account.
- **Markdown Canonical:** Journal content is stored in standard Unicode Markdown for multi-decade portability.
- **Encrypted at Rest:** Room database, FTS indexes, attachments, and thumbnails are encrypted locally from Phase 1A; portable `.chronicle` backups use password-based AEAD encryption independent of device Keystore.
- **No Telemetry / No Confidential Official Records:** Zero external analytics; professional reflection space is strictly for personal learning.

## Build & Test Instructions
```bash
# Build Debug APK
./gradlew assembleDebug        # or .\gradlew.bat assembleDebug on Windows

# Run Unit Tests
./gradlew testDebugUnitTest    # or .\gradlew.bat testDebugUnitTest on Windows

# Run Lint
./gradlew lintDebug            # or .\gradlew.bat lintDebug on Windows
```

## Documentation Index
- [Approved Scope](docs/requirements/APPROVED_SCOPE.md)
- [Phase 0 Approved Decisions Addendum](docs/requirements/PHASE_0_APPROVED_DECISIONS.md)
- [Feature Traceability Matrix (82 Features)](docs/requirements/FEATURE_MATRIX.md)
- [Owner Decisions Register (12/12 Approved)](docs/requirements/OWNER_DECISIONS.md)
- [Phase Status](docs/phases/PHASE_STATUS.md)
- [Architecture Decision Records](docs/adr/)
- [Database Design](docs/architecture/DATABASE_DESIGN.md)
- [Security Threat Model](docs/security/THREAT_MODEL.md)
- [Portable Backup Format](docs/backup-format/BACKUP_FORMAT.md)
- [Testing Strategy](docs/testing/TEST_STRATEGY.md)
