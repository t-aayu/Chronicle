# Chronicle — Phase 1B Physical Device Verification Checklist

## 1. Automated Encrypted Migration & Lifecycle Tests
Connect an Android 10+ (API 29+) device or emulator via ADB and run:
```powershell
.\gradlew.bat connectedDebugAndroidTest
```
- [x] `Phase1BInstrumentedTest.encryptedMigration1To2_preservesPhase1ADataAndCreatesBaselineRevision` (Passed on `CPH2745 - 17`, `0.517s`)
- [x] `Phase1BInstrumentedTest.fullPhase1BLifecycle_revisionsFavoritesTagsArchiveTrashAndExpiry` (Passed on `CPH2745 - 17`, `0.48s`)
- [x] All existing Phase 1A instrumented tests (`EncryptedDatabaseInstrumentedTest`, `MainScreenTest`) continue passing (`3/3` passed on `CPH2745 - 17`).

## 2. Manual Physical-Device Checks (Use Disposable Synthetic Entries)
1. **Upgrade / Migration:** Install Phase 1B over existing Phase 1A data -> verify all entries, drafts, and templates survive and baseline revisions appear.
2. **Revisions (`F06`):** Edit an entry multiple times, verify unchanged saves don't add revisions, view history, pin/unpin a revision, and restore an earlier revision.
3. **Favourites & Bookmarks (`F08`):** Toggle independently from Reader; verify Library -> Favourites & Bookmarks; verify archiving preserves flags and trashing hides from collections.
4. **Tags & Categories (`F09`):** Create, assign, rename, and delete English & Hindi tags and categories; confirm deleting tags/categories never deletes entries.
5. **Archive & Trash (`F10`):** Archive & unarchive; move active & archived entries to Trash and restore to original state; test permanent deletion & Empty Trash confirmation.
6. **Trash Retention:** Change Trash Retention in Settings (7/30/90 days / manual-only) and verify warning when shortening retention.
7. **Persistence & Accessibility:** Force-stop and restart, verify Airplane Mode, check Light/Dark themes, large font scaling, and TalkBack.
