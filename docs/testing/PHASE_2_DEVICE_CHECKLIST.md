# Phase 2 Physical-Device Verification Checklist

Complete on a physical Android device (do not uninstall/clear a real personal journal for recovery tests; use disposable test records or a secondary device):

- [ ] Upgrade from Phase 1C (`v0.1.4-phase1c`) without clearing app data; verify existing entries, chapters, covers, spaces, and drafts survive `MIGRATION_3_4`.
- [ ] **F17 / F18:** Attach multiple photos via Photo Picker, reorder them, add/edit/remove captions, open `FullScreenPhotoViewerDialog`, swipe and pinch-zoom, and verify original bytes remain after deleting source gallery photos.
- [ ] **F21:** Attach PDF and TXT/Markdown/Office documents; open PDF in `LocalPdfViewerDialog` and via external viewer (`ChronicleAttachmentContentProvider` notice); rename label and remove document.
- [ ] **F19 / F20:** Deny microphone permission (verify text journaling still works), grant mic permission, record voice journal, test pause/resume and incoming call/lock interruption, play back with `0.75x`–`2.0x` speed, seek, and add/edit/jump/delete audio bookmarks.
- [ ] **F22:** Share plain/Unicode text, multiple photos, audio, and PDF from external apps into Chronicle; verify new-entry vs existing-entry import, draft preservation, and no auto-publish.
- [ ] **F23:** Download or import local Whisper Tiny ONNX model in Settings; enable Airplane Mode; transcribe English, Hindi, and mixed English-Hindi recordings; test cancellation, transcript editing, and "Insert into Body"; record device model, audio duration, transcription duration, RAM, and thermal notes.
- [ ] **F40:** Verify location tagging is off by default; enable in Settings; deny permission gracefully; capture foreground location on a today's entry; verify backdated entries do NOT auto-attach current location; edit place name and remove location.
- [ ] **Backup & Recovery:** Export multimedia `.chronicle` backup (verifying Whisper models & thumbnails are excluded), test Phase 1 backup compatibility, and restore into an empty secondary installation verifying original photos, documents, audio, bookmarks, transcripts, and locations.
- [ ] Verify Light/Dark themes, TalkBack content descriptions, and large font scaling across media cards.
