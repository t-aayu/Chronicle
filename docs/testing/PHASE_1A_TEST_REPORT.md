# Chronicle — Phase 1A Test Report

**Date:** 2026-11-27  
**Application ID:** `com.chronicle.journal` (`minSdk = 29`, `targetSdk = 36`)  
**Physical Device Tested:** `CPH2745` (`CPH2745IN`, serial `3C15B50070M00000`, Android 17)

---

## 1. Executed Checks
| Check | Command | Status | Result |
|---|---|---|---|
| Debug APK Build | `.\gradlew.bat assembleDebug` | `EXECUTED_PASSED` | Debug APK built (`app/schemas/.../1.json` exported) |
| JVM Unit Tests | `.\gradlew.bat testDebugUnitTest` | `EXECUTED_PASSED` | **33 / 33 passed**, 0 failed, 0 errors, 0 skipped |
| Instrumented Device Tests | `.\gradlew.bat connectedDebugAndroidTest` | `EXECUTED_PASSED` | **3 / 3 passed** on `CPH2745 - 17`, 0 failed, 0 errors, 0 skipped |
| Android Lint | `.\gradlew.bat lintDebug` | `EXECUTED_PASSED` | Exit code 0 (`app/build/reports/lint-results-debug.html`) |

## 2. Physical-Device Instrumented Test Breakdown (`3 / 3` Passed on `CPH2745 - 17`)
- `EncryptedDatabaseInstrumentedTest.androidKeystore_wrapsAndUnwrapsDatabaseKey` (`0.022s`): Verified `AndroidKeyStore` `AES/GCM/NoPadding` key wrapping and unwrapping.
- `EncryptedDatabaseInstrumentedTest.sqlcipherAndFts_encryptAtRestAndRejectWrongKeys` (`0.534s`): Verified SQLCipher DB creation, record insert/retrieve, `FTS4 unicode61` English & Hindi queries, raw DB & WAL sidecar plaintext absence, unkeyed `SQLiteDatabase` rejection, wrong-key rejection, and reopen persistence.
- `MainScreenTest.primaryDestinations_andEmptyState_areDisplayed` (`1.187s`): Verified 5 primary destinations (`Today`, `Timeline`, `Create`, `Chapters`, `Library`) and fresh-install empty state.

## 3. JVM Unit Test Breakdown (`33 / 33` Passed)
- `ChronicleArchiveSpikeTest`: 5/5 passed
- `ChronicleIdAndClockTest`: 2/2 passed
- `ResourceLimitsTest`: 6/6 passed
- `RetentionPoliciesTest`: 7/7 passed
- `MarkdownCodecTest`: 3/3 passed
- `MarkdownSpikeTest`: 1/1 passed
- `DatabaseKeyManagerTest`: 4/4 passed
- `JournalModelsTest`: 2/2 passed
- `EditorViewModelTest`: 3/3 passed

## 4. Remaining Manual UI Checks
Manual exploratory UI checks (TalkBack, large font scaling, interactive editor typing/date-picker/theme switching) remain listed in [PHASE_1A_DEVICE_CHECKLIST.md](PHASE_1A_DEVICE_CHECKLIST.md).
