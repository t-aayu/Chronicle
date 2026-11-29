# Chronicle — Phase 1A Physical Device Verification Checklist

## 1. Automated Runtime Security & UI Tests (Requires ADB + Device/Emulator)
Run on a connected Android 10+ (API 29+) device or emulator:
```powershell
.\gradlew.bat connectedDebugAndroidTest
```
Verifies:
- [x] `EncryptedDatabaseInstrumentedTest.sqlcipherAndFts_encryptAtRestAndRejectWrongKeys` (Passed on `CPH2745 - 17`, `0.534s`).
- [x] `EncryptedDatabaseInstrumentedTest.androidKeystore_wrapsAndUnwrapsDatabaseKey` (Passed on `CPH2745 - 17`, `0.022s`).
- [x] `MainScreenTest.primaryDestinations_andEmptyState_areDisplayed` (Passed on `CPH2745 - 17`, `1.187s`).

## 2. Manual Physical-Device Checks
### Fresh Installation
- [ ] App name displays as `Chronicle`; package ID is `com.chronicle.journal`.
- [ ] Fresh install shows zero fabricated journal entries and empty state `"Your Chronicle begins here"`.
- [ ] Works 100% in Airplane Mode.

### Journal Editor & Reading (`F01`, `F02`, `F05`, `F07`)
- [ ] Create blank entry without title -> displays `"Untitled entry"`.
- [ ] Apply Heading, Bold, Italic, Strikethrough, Code, Bullet/Numbered/Checklist, Quote; switch `Rich <-> Markdown` repeatedly without losing content.
- [ ] Write English, Hindi Devanagari, Emoji, and long text; save and reopen in Reader; edit existing entry and verify `createdAtUtc` is preserved.
- [ ] Backdate an entry and create multiple entries on the same date.
- [ ] Test entry-type selector (all 12 types).

### Draft Recovery (`F04`)
- [ ] Type content, wait ~1s for `"Draft saved"`, force-stop app, reopen, and resume draft from Today/Create.
- [ ] Edit an existing published entry, discard draft, and confirm published entry remains intact.

### Custom Templates (`F03`)
- [ ] Create, preview, edit, and delete a custom template; confirm entries created from it remain unchanged.

### Appearance & Accessibility (`F74`, `F75`)
- [ ] Switch `Follow system`, `Light`, `Dark`, and toggle `Dynamic colour` (API 31+); restart app and confirm persistence.
- [ ] Verify API 29–30 hides/disables dynamic colour gracefully.
- [ ] Test large font scaling (`1.5x`–`2.0x`) and TalkBack navigation on editor toolbar.
