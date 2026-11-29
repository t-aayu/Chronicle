# Phase 2 Test Report

**Date:** 2026-11-29  
**Baseline:** `v0.2.0-phase2` (`ChronicleDatabase` v4, `com.chronicle.journal`, `minSdk = 29`, `targetSdk = 36`)

## 1. Automated Verification Commands

| Command | Result | Scope & Notes |
|---|---|---|
| `.\gradlew.bat assembleDebug testDebugUnitTest lintDebug compileDebugAndroidTestKotlin` | **PASSED** (`exit 0`, `5m 41s`) | Debug APK assembly, 48/48 JVM unit tests, Android Lint, `androidTest` Kotlin compilation, Room schema `4.json` export |
| `.\gradlew.bat connectedDebugAndroidTest` (`nexus_test` AVD, API 34) | **PASSED** (`exit 0`, `5m 15s`, `10/10` tests) | Encrypted `v3->v4` migration, full multimedia lifecycle, revision attachment safety, Share Intent validation, location policy, multimedia `.chronicle` backup/recovery across different keys |
| Physical-device Whisper EN/HI benchmark & manual UI checks | **PENDING** | See [PHASE_2_DEVICE_CHECKLIST.md](PHASE_2_DEVICE_CHECKLIST.md) |

## 2. JVM Unit Test Breakdown (`48/48` Passed, `0` Failed, `0` Skipped)
- `ChronicleArchiveSpikeTest`: 5/5
- `EarlyPortableRecoveryTest`: 5/5
- `ChronicleIdAndClockTest`: 2/2
- `ResourceLimitsTest`: 6/6
- `RetentionPoliciesTest`: 7/7
- `MarkdownCodecTest`: 3/3
- `MarkdownSpikeTest`: 1/1
- `Phase2MediaAndFeaturesTest`: 4/4 (PDF/MD import, executable `MZ`/`ELF` rejection, M4A chunked seeking, 16 kHz resampling & 80-bin Mel spectrogram, Phase 1 `.chronicle` DTO backward compatibility)
- `DatabaseKeyManagerTest`: 4/4
- `ChapterCycleAndDateTest`: 4/4
- `LabelNormalizationTest`: 2/2
- `JournalModelsTest`: 2/2
- `EditorViewModelTest`: 3/3

## 3. Emulator Instrumented Tests (`10/10` Passed on `nexus_test(AVD) - 14`)
- `EncryptedDatabaseInstrumentedTest`: 2/2 (`androidKeystore_wrapsAndUnwrapsDatabaseKey`, `sqlcipherAndFts_encryptAtRestAndRejectWrongKeys`)
- `Phase1BInstrumentedTest`: 2/2 (`encryptedMigration1To2_preservesPhase1ADataAndCreatesBaselineRevision`, `fullPhase1BLifecycle_revisionsFavoritesTagsArchiveTrashAndExpiry`)
- `Phase1CInstrumentedTest`: 2/2 (`portableBackupAndEmptyDestinationRecovery_worksAcrossDifferentKeysAndRejectsNonEmpty`, `encryptedMigrationToV3_preservesDataAndSeedsSpaces`)
- `Phase2InstrumentedTest`: 3/3 (`encryptedMigration3To4_preservesExistingDataAndCreatesPhase2Tables`, `shareIntentParserAndLocationPolicy_enforceSecurityAndBackdatingRules`, `multimediaLifecycleRevisionSafetyAndPortableRecovery_worksEndToEnd`)
- `MainScreenTest`: 1/1 (`primaryDestinations_andEmptyState_areDisplayed`)

## 4. Transcription Benchmark Status
- **Status:** `NOT_BENCHMARKED_ON_PHYSICAL_DEVICE` (no physical device attached; Whisper ONNX runtime `1.20.0` packaged and audio feature pipeline unit-tested, EN/HI/Hinglish hardware benchmark pending on physical device).
