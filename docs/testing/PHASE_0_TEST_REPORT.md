# Chronicle — Phase 0 Test Report (Closeout)

**Phase:** Phase 0 Closeout (`v0.1.1-phase0`)  
**Application ID:** `com.chronicle.journal` (`minSdk = 29`, `targetSdk = 36`)  
**Date:** 2026-11-27  
**Build & Test Command:** `.\gradlew.bat clean assembleDebug testDebugUnitTest lintDebug compileDebugAndroidTestKotlin`

---

## 1. Summary of Executed Checks

| Check | Command | Status | Result |
|---|---|---|---|
| Clean Debug APK Build | `.\gradlew.bat clean assembleDebug` | `EXECUTED_PASSED` | Exit code 0 (`package="com.chronicle.journal"`, `allowBackup="false"`) |
| JVM Unit Tests | `.\gradlew.bat testDebugUnitTest` | `EXECUTED_PASSED` | **22 / 22 passed**, 0 failed, 0 errors, 0 skipped |
| Instrumented Test Compile | `.\gradlew.bat compileDebugAndroidTestKotlin` | `EXECUTED_PASSED` | Exit code 0 (`com.chronicle.journal.ui.main.MainScreenTest`) |
| Android Lint | `.\gradlew.bat lintDebug` | `EXECUTED_PASSED` | Exit code 0 (`app/build/reports/lint-results-debug.html`) |

## 2. Unit Test Breakdown (22 / 22 Passed)
- `ChronicleArchiveSpikeTest` (`5/5` passed): `.chronicle` PBKDF2-HMAC-SHA256 + AES-256-GCM round-trip, wrong-password rejection (`AEADBadTagException`), tampered-ciphertext detection, tampered-header AAD detection, zip-slip/drive-letter/invalid-path rejection.
- `ChronicleIdAndClockTest` (`2/2` passed): UUID generation/validation, injected `ClockProvider` & `ZoneId` determinism across UTC/IST leap-day boundary.
- `ResourceLimitsTest` (`6/6` passed): IEC binary units, 50/100/250 MiB exact & 1-byte-over attachment limits, 16 GiB / 100k default & 128 GiB / 500k authorized advanced archive limits, absolute ceiling rejection, checked arithmetic overflow (`checkedAdd`, `checkedMultiply`), negative sizes, storage preflight, 100:1 / 10:1 compression warning thresholds, 4 GiB AI model soft cap.
- `RetentionPoliciesTest` (`7/7` passed): `3/2/1` scheduled backup retention, invalid negative/zero-total rejection, `MANUAL` and `PRE_RESTORE_SAFETY` pruning protection, 30-day / manual-only trash retention, 100-revision / 20-recent / original-published / pinned / referenced revision protection.
- `MarkdownSpikeTest` (`1/1` passed): CommonMark round-trip determinism with Hindi Devanagari, mixed English-Hindi, Emoji, nested lists, checklists, `chronicle-media://` references.
- `MainScreenViewModelTest` (`1/1` passed): Initial `Loading` state emission.

## 3. Not Executed / Pending Runtime Verification Gates
| Check | Classification | Reason |
|---|---|---|
| `connectedDebugAndroidTest` (`MainScreenTest`) | `NOT_EXECUTED` / `REQUIRES_PHYSICAL_DEVICE` | No physical device or emulator attached in Phase 0 environment |
| SQLCipher runtime DB + encrypted FTS (`unicode61`) | `NOT_EXECUTED` / `REQUIRES_PHYSICAL_DEVICE` | Mandatory Phase 1A runtime verification gate |
| Android Keystore `MasterKey`, `BiometricPrompt`, SAF, Mic, GPS | `REQUIRES_PHYSICAL_DEVICE` | Scheduled for respective implementation phases (`PHYSICAL_DEVICE_CHECKLIST.md`) |
