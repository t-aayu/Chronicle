# Phase 1C Test Report

**Date:** 2026-11-29  
**Baseline:** `v0.1.4-phase1c` (Room Schema `v3`, `com.chronicle.journal`, `minSdk = 29`, `targetSdk = 36`)

## 1. Automated Verification Commands

| Command | Result | Scope & Notes |
|---|---|---|
| `.\gradlew.bat assembleDebug testDebugUnitTest lintDebug compileDebugAndroidTestKotlin` | **PASSED** (`exit 0`, `1m 20s`) | Full debug APK assembly, all JVM unit tests, Android Lint, and `androidTest` Kotlin compilation |
| `adb devices -l` | `emulator-5554` (`nexus_test` AVD, API 34) | Emulator booted and attached via ADB |
| `.\gradlew.bat connectedDebugAndroidTest` | **PASSED** (`exit 0`, `1m 44s`, `7/7` tests) | `EncryptedDatabaseInstrumentedTest` (2), `Phase1BInstrumentedTest` (2), `Phase1CInstrumentedTest` (2), `MainScreenTest` (1) |

## 2. JVM Unit Test Breakdown (`44/44` Passed, `0` Failed, `0` Skipped)

| Test Suite | Tests | Failures | Skipped |
|---|---:|---:|---:|
| `ChronicleArchiveSpikeTest` | 5 | 0 | 0 |
| `EarlyPortableRecoveryTest` | 5 | 0 | 0 |
| `ChronicleIdAndClockTest` | 2 | 0 | 0 |
| `ResourceLimitsTest` | 6 | 0 | 0 |
| `RetentionPoliciesTest` | 7 | 0 | 0 |
| `MarkdownCodecTest` | 3 | 0 | 0 |
| `MarkdownSpikeTest` | 1 | 0 | 0 |
| `DatabaseKeyManagerTest` | 4 | 0 | 0 |
| `ChapterCycleAndDateTest` | 4 | 0 | 0 |
| `LabelNormalizationTest` | 2 | 0 | 0 |
| `JournalModelsTest` | 2 | 0 | 0 |
| `EditorViewModelTest` | 3 | 0 | 0 |
| **Total** | **44** | **0** | **0** |

## 3. Instrumented Tests Executed on `nexus_test(AVD) - 14` (`7/7` Passed, `0` Failed, `0` Skipped)
- `EncryptedDatabaseInstrumentedTest`:
  - `androidKeystore_wrapsAndUnwrapsDatabaseKey` (`0.02s`)
  - `sqlcipherAndFts_encryptAtRestAndRejectWrongKeys` (`2.68s`)
- `Phase1BInstrumentedTest`:
  - `encryptedMigration1To2_preservesPhase1ADataAndCreatesBaselineRevision` (`1.415s`)
  - `fullPhase1BLifecycle_revisionsFavoritesTagsArchiveTrashAndExpiry` (`1.091s`)
- `Phase1CInstrumentedTest`:
  - `portableBackupAndEmptyDestinationRecovery_worksAcrossDifferentKeysAndRejectsNonEmpty` (`10.397s`)
  - `encryptedMigrationToV3_preservesDataAndSeedsSpaces` (`1.21s`)
- `MainScreenTest`:
  - `primaryDestinations_andEmptyState_areDisplayed` (`7.447s`)
