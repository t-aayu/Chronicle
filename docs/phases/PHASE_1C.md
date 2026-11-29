# Phase 1C — Chapters, Journal Spaces, and Early Portable Recovery

**Target Version:** `v0.1.4-phase1c`  
**Status:** `VERIFIED_ON_EMULATOR` (`44/44` JVM unit tests, `7/7` `connectedDebugAndroidTest` instrumented tests on `nexus_test` AVD API 34, `assembleDebug`, and `lintDebug` passed; manual UI checks remain in `PHASE_1_DEVICE_CHECKLIST.md`).

## Authorised Scope Implemented
- **F11 — Life Chapters with Start and End Dates:** Start date required, optional end date (ongoing chapters supported), validation rejecting `endDate < startDate`, time filters (`All`, `Ongoing`, `Past`, `Upcoming`).
- **F12 — Overlapping Chapters:** Many-to-many `entry_chapters` composite cross-reference allowing entries to belong to multiple concurrent chapters, managed from both the Reader and Chapter Detail screens.
- **F13 — Chapter Cover Photographs and Descriptions:** Encrypted at rest in app-private `ManagedMediaStore` (`DEK_MEDIA`, chunked AES-256-GCM, 50 MiB photo limit, SHA-256 verification, magic-byte MIME sniffing, encrypted `<=512px` thumbnails, Photo Picker / SAF import, orphan cleanup).
- **F14 — Subchapters and Collections:** Cycle-free parent-child `chapters` hierarchy (`wouldCreateCycle` validation, non-destructive parent deletion) and flat named `collections` (`entry_collections` many-to-many).
- **F15 — Chapter-Specific Timelines:** Chronological timeline on `ChapterDetailScreen` showing only explicit non-trashed chapter members.
- **F16 — Personal and Professional Journal Spaces:** Shared encrypted SQLCipher database with `journal_spaces` (`personal`, `professional`), space selector in Editor and Reader, persistent `SpaceFilter` (`All Spaces`, `Personal`, `Professional`) on `Today` and `Timeline`, and non-confidential official-records reminder in Professional space.
- **Mandatory Early Portable Backup & Empty-Destination Recovery Gate:** Streaming `.chronicle` password-protected AEAD container (`CHR2`, PBKDF2-HMAC-SHA256 + 64 KiB chunked AES-256-GCM) exporting all Phase 1 tables, preferences, and encrypted chapter cover photos; inspects/verifies without device Keystore and restores **only** into a genuinely empty journal (rejecting non-empty destinations without modifying existing data).

## Schema & Migration
- `ChronicleDatabase` bumped from `version = 2` to `version = 3` (`3.json` exported).
- Explicit `MIGRATION_2_3` creates `journal_spaces`, `attachments`, `chapters`, `collections`, `entry_chapters`, `entry_collections`, indexes `journal_entries(spaceId)`, adds `spaceId` to `journal_drafts`, and seeds `personal` and `professional` spaces.
