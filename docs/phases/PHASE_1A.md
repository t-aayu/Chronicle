# Chronicle — Phase 1A: Application Shell and Journal Editor

**Target Release:** `v0.1.2-phase1a`  
**Status:** `PHASE_1A_COMPLETE` (Automated JVM + Physical-Device SQLCipher/Keystore/FTS/UI Gates Passed)

## Verified Runtime Gates (`CPH2745 - 17`)
- `connectedDebugAndroidTest` passed **3 / 3** tests on physical device `CPH2745`:
  - `EncryptedDatabaseInstrumentedTest.sqlcipherAndFts_encryptAtRestAndRejectWrongKeys`
  - `EncryptedDatabaseInstrumentedTest.androidKeystore_wrapsAndUnwrapsDatabaseKey`
  - `MainScreenTest.primaryDestinations_andEmptyState_areDisplayed`
- JVM unit tests passed **33 / 33**; `assembleDebug` and `lintDebug` passed.
- Early Phase 1 portable `.chronicle` backup/restore safety gate remains scheduled before real-world personal journal use.
