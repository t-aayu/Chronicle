# Phase 1 Physical-Device Verification Checklist

Carry-forward checklist for consolidated Phase 1 (`1A` + `1B` + `1C`) manual and on-device checks once a physical Android device is attached.

## 1. Automated Device Suite
- [ ] Attach physical device via USB/ADB (`adb devices -l`) and run:
  ```powershell
  .\gradlew.bat connectedDebugAndroidTest
  ```
- [ ] Confirm `Phase1CInstrumentedTest`, `Phase1BInstrumentedTest`, `EncryptedDatabaseInstrumentedTest`, and `MainScreenTest` all pass.

## 2. Phase 1A / 1B Carry-Forward Manual Checks
- [ ] Process-kill recovery: type an unsaved draft in `EditorScreen`, wait >= 1s for autosave, force-stop app, reopen, and verify draft resumes cleanly.
- [ ] Light / Dark / Dynamic Material 3 theme switching (`F74`, `F75`) and readable contrast.
- [ ] Revision history restore (`F06`) with active-draft conflict prompt.
- [ ] Trash expiry (`F10`) and permanent deletion confirmation.

## 3. Phase 1C Manual UI & Recovery Checks
- [ ] **F11 / F12:** Create two overlapping chapters (one ongoing, one bounded); verify invalid `endDate < startDate` is rejected; assign one entry to both chapters.
- [ ] **F13:** Pick a chapter cover photograph, verify thumbnail renders, delete/move the original photo from device gallery, reopen app, and verify encrypted cover still renders.
- [ ] **F14:** Create a subchapter, verify parent deletion promotes/unlinks subchapters without deleting entries; create and rename a flat Collection in Library.
- [ ] **F15:** Open `ChapterDetailScreen` and confirm timeline lists only explicit non-trashed chapter members in chronological occurrence order.
- [ ] **F16:** Switch `SpaceFilter` (`All Spaces`, `Personal`, `Professional`) on `Today` and `Timeline`, verify Professional reminder banner appears, restart app, and confirm filter persists.
- [ ] **Early Portable Recovery:** Export a `.chronicle` backup with a password, attempt restore into the non-empty app (must reject without modifying data), clear app data / install on a second device, inspect backup, and restore into the empty journal — verify entries, chapters, cover photo, collections, spaces, and preferences return intact.
