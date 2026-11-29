# Phase 2 — Media, Attachments and Capture (Consolidated)

**Version:** `v0.2.0-phase2`  
**Status:** `PHASE_2_IMPLEMENTATION_COMPLETE_DEVICE_VERIFICATION_PENDING` (`48/48` JVM tests, `10/10` emulator instrumented tests on `nexus_test` API 34, `assembleDebug`, and `lintDebug` passed; physical-device manual checks and EN/HI Whisper hardware benchmark remain pending in `PHASE_2_DEVICE_CHECKLIST.md`).

## 1. Database Schema (`v4`) & Migration
- `ChronicleDatabase` updated from `v3` to `v4` with exported schema `4.json` and explicit `MIGRATION_3_4`.
- Extended `attachments` with `originalFileName`, `durationMs`, `sampleRateHz`, `codec`, `transcriptText`, `transcriptLanguage`, `transcriptStatus`, `transcriptUpdatedAtUtc`.
- Added `entry_attachment_cross_ref`, `draft_attachment_cross_ref`, `revision_attachment_refs`, `audio_bookmarks`, `entry_locations`, and `draft_locations`.

## 2. Unified Managed Media Storage
- `ManagedMediaStore` (`filesDir/media/`) encrypts photos (50 MiB), documents (100 MiB), audio (250 MiB), and chapter covers at rest via chunked AES-256-GCM (`CME1`, 64 KiB chunks) with Keystore-wrapped `DEK_MEDIA`.
- Original bytes are preserved verbatim; SHA-256 integrity hashes and magic-byte MIME validation reject empty files and executables (`MZ`, `ELF`, `dex`, `.apk`/`.exe`/`.sh`).
- `ChronicleAttachmentContentProvider` streams decrypted bytes via read-only `ParcelFileDescriptor` pipes (`FLAG_GRANT_READ_URI_PERMISSION`) without exposing persistent plaintext files on disk.

## 3. Recording, Playback & On-Device Transcription
- **Recording (`F19`):** `ChronicleAudioRecorder` captures `AAC-LC/M4A` (`44.1 kHz`, `96 kbps`) into app-private staging, pauses on audio focus loss/interruptions, supports pause/resume/cancel, recovers interrupted recordings on startup, and seals into chunked AES-256-GCM storage immediately on stop. *Honest limitation:* while `MediaRecorder` is actively recording, the in-progress staging file in private `filesDir/media/staging/` is unencrypted until stopped/sealed.
- **Playback & Bookmarks (`F20`):** `ChronicleAudioPlayer` uses `androidx.media3:media3-exoplayer` (`1.6.1`) with `ChunkedEncryptedAudioDataSource` for random-access O(1) chunk seeking without writing plaintext audio to disk, supporting `0.75x`–`2.0x` playback speeds and persistent timestamped `AudioBookmark`s.
- **Transcription (`F23`):** `LocalWhisperTranscriber` uses `com.microsoft.onnxruntime:onnxruntime-android` (`1.20.0`) + `MediaExtractor`/`MediaCodec` 16 kHz mono decoding + 80-bin log-Mel spectrogram (`WhisperAudioFeatures`). Models (`whisper-tiny` multilingual ONNX, ~78 MB) are excluded from the APK and backups, managed by `WhisperModelManager` via explicit user download or local SAF import, with SHA-256 verification and cancellation. Audio never leaves the device and no cloud fallback exists.

## 4. Permissions & Privacy
- `RECORD_AUDIO`: requested only when user initiates voice recording.
- `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION`: foreground-only (`ForegroundLocationCapturer` via `LocationManager`), disabled by default, never auto-attached to backdated entries (`occurredDate != today`), no `ACCESS_BACKGROUND_LOCATION`.
- `INTERNET`: narrowly scoped to explicit user-authorised Whisper model download in Settings.

## 5. Multimedia Portable Backup Compatibility
- Extended `StreamingChronicleContainer` (`CHR2`) and `EarlyBackupRestoreManager` to export/restore `entry_attachment_cross_ref`, `draft_attachment_cross_ref`, `revision_attachment_refs`, `audio_bookmarks`, `entry_locations`, `draft_locations`, and original attachment binaries (using bounded-memory streaming `importRawOriginalFileForRestore`), while excluding Whisper models, thumbnails, and staging files.
- Existing Phase 1 `.chronicle` backups remain backward-compatible via defaulted DTO fields.
