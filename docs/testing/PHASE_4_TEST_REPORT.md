# Phase 4 Test Report (`v0.4.0-phase4`)

## 1. Commands Executed & Results
- `.\gradlew.bat assembleDebug testDebugUnitTest lintDebug compileDebugAndroidTestKotlin`: **PASSED** (exit code `0`)
- `.\gradlew.bat testDebugUnitTest --rerun-tasks`: **PASSED** — **`57/57` JVM unit tests passed** (`0` failed, `0` skipped), including `Phase4SearchStreakAndEligibilityTest`.
- `.\gradlew.bat connectedDebugAndroidTest` on `nexus_test(AVD) - 14` (`emulator-5554`): **PASSED** — **`15/15` instrumented tests passed** (`0` failed, `0` skipped), including `Phase4InstrumentedTest`.

## 2. Phase 4 Automated Coverage
- **JVM (`Phase4SearchStreakAndEligibilityTest`):**
  - `RecordEligibilityPolicy` (sealed letters, trash, drafts, archive toggle, memory opt-out).
  - `FtsQuerySanitizer` (English, Hindi/Devanagari, operators, quotes, malformed queries).
  - `MarkdownWordCounter` (Markdown syntax stripping + English/Hindi Unicode tokens).
  - `StreakCalculator` (yesterday continuation until today ends, leap-year Feb 29 continuity, gap reset).
  - `OnThisDayPolicy` (exact Feb 29 leap-day policy).
- **Android Emulator (`Phase4InstrumentedTest` on SQLCipher):**
  - Encrypted `MIGRATION_1_2` → `MIGRATION_5_6` preserving legacy entries with `excludeFromMemories = false`.
  - FTS4 English & Hindi search across entries & lessons, combined filters, and sealed future-letter exclusion.
  - Overlapping parent/child chapter statistics deduplication (`directEntryCount = 1`, `totalWithDescendantsCount = 1`).
  - `excludeFromMemories` update without creating a new `EntryRevisionEntity`.
  - Portable `.chronicle` backup & empty-destination restore preserving `excludeFromMemories` and rebuilding `chronicle_search_fts`.
  - Synthetic 1,000 / 10,000 / 100,000 encrypted dataset query benchmarks.

## 3. Carried-Forward Pending Manual/Physical-Device Checks
- Physical-device Whisper ONNX end-to-end transcription verification (carried forward from Phase 2).
- Physical-device OS notification delivery & WorkManager reboot persistence checks (carried forward from Phase 3).
- Physical-device UI/gesture walkthrough in `docs/testing/PHASE_4_DEVICE_CHECKLIST.md`: `NOT_RUN` (no physical device attached).
