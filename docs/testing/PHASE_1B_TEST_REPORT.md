# Chronicle — Phase 1B Test Report

**Date:** 2026-11-27  
**Application ID:** `com.chronicle.journal` (`minSdk = 29`, `targetSdk = 36`, Room Schema `v2`)  
**Physical Device Tested:** `CPH2745` (`CPH2745IN`, serial `3C15B50070M00000`, Android 17)

---

## 1. Executed Checks
| Check | Command | Status | Result |
|---|---|---|---|
| Debug APK Build | `.\gradlew.bat assembleDebug` | `EXECUTED_PASSED` | Debug APK built (`app/schemas/.../2.json` exported) |
| JVM Unit Tests | `.\gradlew.bat testDebugUnitTest` | `EXECUTED_PASSED` | **35 / 35 passed**, 0 failed, 0 errors, 0 skipped |
| Device Instrumented Tests | `.\gradlew.bat connectedDebugAndroidTest` | `EXECUTED_PASSED` | **5 / 5 passed** on `CPH2745 - 17`, 0 failed, 0 errors, 0 skipped |
| Android Lint | `.\gradlew.bat lintDebug` | `EXECUTED_PASSED` | Exit code 0 (`app/build/reports/lint-results-debug.html`) |

## 2. Physical-Device Instrumented Test Breakdown (`5 / 5` Passed on `CPH2745 - 17`)
- `Phase1BInstrumentedTest.encryptedMigration1To2_preservesPhase1ADataAndCreatesBaselineRevision` (`0.517s`): Created encrypted SQLCipher v1 DB, inserted Phase 1A entry + draft, ran `MIGRATION_1_2`, verified data preservation and migrated baseline revision creation.
- `Phase1BInstrumentedTest.fullPhase1BLifecycle_revisionsFavoritesTagsArchiveTrashAndExpiry` (`0.48s`): Verified revision creation, unchanged-save skip, pinning, restore, favourites/bookmarks across archive/trash, Hindi tag & duplicate rejection, non-destructive tag/category deletion, archive/trash/restore state preservation, permanent delete marker, and FTS cleanup.
- `EncryptedDatabaseInstrumentedTest.androidKeystore_wrapsAndUnwrapsDatabaseKey` (`0.041s`)
- `EncryptedDatabaseInstrumentedTest.sqlcipherAndFts_encryptAtRestAndRejectWrongKeys` (`0.841s`)
- `MainScreenTest.primaryDestinations_andEmptyState_areDisplayed` (`1.362s`)
