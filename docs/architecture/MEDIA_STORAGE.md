# Chronicle — Managed Media Storage Contract

## 1. Storage Principles
- All imported/recorded media is stored exclusively in app-private encrypted storage (`context.filesDir/media/`), never in shared external storage.
- Original attachment bytes are preserved verbatim (no forced lossy recompression of originals).
- Each attachment has a stable UUID (`Attachment.id`), SHA-256 integrity hash (`sha256Hex`), verified MIME type (inspected from magic bytes + resolver, not filename alone), and exact `byteSize`.
- All sensitive attachments and thumbnails are encrypted at rest using AES-256-GCM (streaming chunked AEAD for large files) with device-local keys wrapped by Android Keystore.
- External viewers receive temporary `FileProvider` `content://` grants (`FLAG_GRANT_READ_URI_PERMISSION`) over decrypted-on-demand or short-lived cache streams, with explicit user warning that external apps may retain copies.

## 2. Attachment Lifecycle & Crash Recovery
1. **Import / Record:** Stream input -> validate actual streamed bytes against per-attachment limits (`OD-001`: 50 MiB photo, 100 MiB document, 250 MiB audio; checked 64-bit counter) & magic bytes -> write to `media/staging/<uuid>.tmp` while computing SHA-256 and encrypting. Never rely solely on `ContentResolver` size metadata, never load complete attachments into memory, and preserve the original journal entry if import fails.
2. **Atomic Publication:** Move staged encrypted file to `media/blobs/<uuid>.enc`, generate encrypted thumbnail if image/PDF, and insert `Attachment` + `EntryAttachmentCrossRef` inside a single Room `@Transaction`.
3. **Crash Recovery / Orphan Reconciliation:**
   - Staged `.tmp` files older than temporary lifetime or without DB record are cleaned on startup/worker maintenance.
   - Blobs in `media/blobs/` with no matching `Attachment` row are quarantined/cleaned after grace check.
   - `Attachment` rows whose blob is missing are flagged as corrupted rather than silently deleted.
4. **Safe Deletion:** Permanent deletion of an entry decrements logical references; a blob is deleted **only** when zero `EntryAttachmentCrossRef`, `EntryRevision` snapshots, or `Chapter.coverAttachmentId` references remain.
