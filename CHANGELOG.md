# Changelog

All notable changes to Chronicle — Officer's Journal will be documented in this file.

## [0.4.1] - 2026-12-03
### Changed
- Updated the app launcher icon to a minimalist Material 3 design (warm cream background, gold arc and star, forest green quill, plus Android 13+ monochrome themed icon and density mipmap PNGs).

## [0.4.0-phase4] - 2026-11-29 (Phase 4)
### Added
- Room Schema `v6` with explicit `MIGRATION_5_6` and exported `6.json` adding `excludeFromMemories` on `journal_entries`, timeline/activity indexes, and `chronicle_search_fts` (`FTS4 unicode61`).
- Centralised `RecordEligibilityPolicy` across Timeline, Calendar, Memories, Search, and Statistics (excluding drafts, trash, locked entries, and sealed future letters).
- Implemented `TimelineAndCalendarView` and `MilestonesScreen` (`F34`, `F35`, `F37`) with newest/oldest sorting, incremental paging, monthly grouped entry counts, selected-date entry creation, and year-grouped milestone browsing.
- Implemented `On This Day` (with exact Feb 29 leap-day policy), `Rediscover a memory` with recent-resurfacing avoidance, per-entry `excludeFromMemories` toggle without creating content revisions, and global `memoriesEnabled` preference in `SettingsScreen` (`F36`, `F38`, `F39`).
- Implemented `SearchScreen` (`F41`–`F44`) with `FtsQuerySanitizer`, debounced search across English/Hindi entries, tags, categories, chapters, collections, photo captions, transcripts, locations, reflections, lessons, and decisions, plus unified filter bottom sheet and removable chips.
- Implemented `StatisticsScreen` (`F45`–`F49`) with yearly writing-activity heatmap (`publishedAtUtc` local dates), calm consistency streaks, `MarkdownWordCounter`, deduplicated `ChapterStatistics`, and tappable Tag & Category analytics.
- Extended `.chronicle` backup/restore to preserve `excludeFromMemories` and `memoriesEnabled` and rebuild `chronicle_search_fts` on restore while maintaining Phase 1–3 compatibility.
- Added `Phase4SearchStreakAndEligibilityTest` (`57/57` JVM tests passing) and `Phase4InstrumentedTest` (`15/15` emulator tests passing on `nexus_test`, including 1k/10k/100k dataset benchmarks).

## [0.3.0-phase3] - 2026-11-29 (Phase 3)
### Added
- Room Schema `v5` with explicit `MIGRATION_4_5` and exported `5.json` adding `reflection_metadata`, `lessons`, `lesson_tag_cross_ref`, `decisions`, `decision_reviews`, `decision_tag_cross_ref`, `future_letters`, and `local_reminders`.
- Implemented `ReflectionPeriodCalculator` (Monday–Sunday weeks, leap-year months, calendar years) and 12 built-in system templates (Daily, Weekly, Monthly, Annual, and 8 non-confidential Professional Reflection templates) (`F24`–`F28`).
- Implemented `LessonsLibraryScreen` and manual `Extract Lesson` workflow from `ReaderScreen` retaining source entry & revision references with `ON DELETE SET NULL` independence (`F29`–`F30`).
- Implemented `DecisionJournalScreen` and `DecisionDetailScreen` with immutable original rationale, review scheduling (`7d`, `30d`, `90d`, `6m`, `1y`, custom date), rescheduling, cancellation, and completion (`F31`–`F32`).
- Implemented `FutureLettersScreen` (`DRAFT`, `SEALED`, `AVAILABLE`, `OPENED`), sealed-letter exclusion from `JournalEntryDao` ordinary feeds, deliberate early-opening confirmation, and reusable privacy-safe WorkManager `LocalReminderScheduler` / `ChronicleReminderWorker` (`F33`).
- Extended `.chronicle` portable backup & empty-destination recovery (`data/phase3_structured.json`) with reminder reconstruction while preserving Phase 1 & Phase 2 backup compatibility.
- Added `Phase3ReflectionPeriodAndTemplatesTest` (`52/52` JVM tests passing) and `Phase3InstrumentedTest` (`12/12` emulator tests passing on `nexus_test`).

## [0.2.0-phase2] - 2026-11-29 (Phase 2)
### Added
- Room Schema `v4` with explicit `MIGRATION_3_4` and exported `4.json`, extending `attachments` and adding `entry_attachment_cross_ref`, `draft_attachment_cross_ref`, `revision_attachment_refs`, `audio_bookmarks`, `entry_locations`, and `draft_locations`.
- Unified `ManagedMediaStore` (`CME1` chunked AES-256-GCM) supporting photographs (`50 MiB`), documents (`100 MiB`, rejecting executables), audio (`250 MiB`), random-access `ChunkedMediaReader`, and `ChronicleAttachmentContentProvider` read-only pipe grants.
- Multiple photographs per entry (`F17`), captions, ordering, thumbnail grid, and pinch-zoom `FullScreenPhotoViewerDialog` (`F18`).
- Document attachments with local `PdfRenderer` viewer and controlled external open (`F21`).
- `ChronicleAudioRecorder` (`AAC-LC/M4A`, pause/resume, focus-loss handling, interrupted-recording recovery) (`F19`), `ChronicleAudioPlayer` (Media3 ExoPlayer with chunked AES-256-GCM streaming, `0.75x`–`2.0x` speed, and `AudioBookmark`s) (`F20`).
- Android Share Sheet (`ACTION_SEND` / `ACTION_SEND_MULTIPLE`) validation and draft import (`F22`).
- Offline Whisper ONNX transcription (`onnxruntime-android`, `WhisperModelManager`, `LocalWhisperTranscriber`) (`F23`).
- Foreground-only optional location tagging (`ForegroundLocationCapturer`, disabled by default, backdated-entry guard) (`F40`).
- Extended `.chronicle` portable backup & empty-destination recovery for multimedia, captions, bookmarks, transcripts, and locations with Phase 1 backward compatibility.
- Added `Phase2MediaAndFeaturesTest` (`48/48` JVM unit tests passing) and `Phase2InstrumentedTest` (`10/10` emulator tests passing on `nexus_test`).

## [0.1.4-phase1c] - 2026-11-29 (Phase 1C)
### Added
- Room Schema v3 with explicit `MIGRATION_2_3` (adding `journal_spaces`, `attachments`, `chapters`, `collections`, `entry_chapters`, `entry_collections`, `spaceId` index on `journal_entries`, and `spaceId` on `journal_drafts`) and exported `3.json`.
- Implemented Life Chapters with start/end dates and validation (`F11`), overlapping many-to-many chapter membership (`F12`), encrypted chapter cover photos & thumbnails in `ManagedMediaStore` (`F13`, 50 MiB limit, SHA-256), cycle-free subchapters & flat collections (`F14`), chapter-specific timelines (`F15`), and Personal/Professional journal spaces with persistent space filter and official-records reminder (`F16`).
- Implemented Early Portable `.chronicle` Backup & Empty-Destination Recovery (`StreamingChronicleContainer` `CHR2`, `EarlyBackupRestoreManager`, `EarlyBackupRestoreScreen`), supporting device-independent restore into genuinely empty journals and rejecting non-empty destinations.
- Consolidated future implementation roadmap (`Phase 2`–`Phase 7`) in `PHASE_STATUS.md` and `TODO.md`.
- Added `ChapterCycleAndDateTest`, `EarlyPortableRecoveryTest` (`44/44` JVM unit tests passing), and `Phase1CInstrumentedTest` (compiled, awaiting attached physical device).

## [0.1.3-phase1b] - 2026-11-27 (Phase 1B)
### Added
- Room Schema v2 with explicit `MIGRATION_1_2` (preserving Phase 1A entries/drafts/templates and generating baseline revisions) and exported `2.json`.
- Implemented Revision History (`F06`: immutable snapshots, unchanged-save skip, pin/unpin, non-destructive restore, 100/20/original/pinned retention pruning).
- Implemented independent Favourites & Bookmarks (`F08`), Unicode/Hindi Tags & Categories (`F09`), and Archive / Trash / Recovery / Permanent Deletion / WorkManager `TrashExpiryWorker` (`F10`).
- Added `LabelNormalizationTest` (35/35 JVM unit tests passing) and `Phase1BInstrumentedTest` (compiled, awaiting device).

## [0.1.2-phase1a] - 2026-11-27 (Phase 1A)
### Added
- Implemented encrypted Room + SQLCipher (`ChronicleDatabase` v1, exported schema `1.json`) with Android Keystore AES-256-GCM key wrapping (`DatabaseKeyManager`) and fail-closed `DatabaseInitializer`.
- Added `JournalEntryEntity`, `JournalDraftEntity`, `JournalTemplateEntity`, `TemplateVersionEntity`, and `JournalEntryFtsEntity` (`FTS4 unicode61`).
- Implemented `RoomJournalRepository`, `RoomTemplateRepository`, `DataStorePreferencesRepository`, and `ChronicleAppContainer`.
- Implemented `MarkdownCodec` and dual-mode `EditorScreen` (`Rich Text` and `Markdown` modes), `ReaderScreen`, `TemplatesScreen`, `SettingsScreen`, and `ChronicleHomeShell` (`Today`, `Timeline`, `Create`, `Chapters`, `Library`) covering `F01`–`F05`, `F07`, `F74`, `F75`.
- Added Phase 1A JVM unit tests (`33/33` passing) and `EncryptedDatabaseInstrumentedTest` (compiled, awaiting physical device/emulator).

## [0.1.1-phase0] - 2026-11-27 (Phase 0 Closeout)
### Changed
- Migrated `applicationId`, Android `namespace`, and all Kotlin source/test packages from `com.example.chronicle` to `com.chronicle.journal` (`OD-012`).
- Consolidated all 12 owner-approved decisions (`OD-001`–`OD-012`) into `PHASE_0_APPROVED_DECISIONS.md`, `OWNER_DECISIONS.md`, architecture/security/backup contracts, and ADRs.
- Updated `ResourceLimits.kt` with 16 GiB / 100k default and 128 GiB / 500k controlled advanced mode (`OD-002`), compression warning thresholds, and 4 GiB AI soft cap (`OD-010`).
- Added `RetentionPolicies.kt` for `3/2/1` scheduled backup retention (`OD-003`), 30-day configurable trash retention (`OD-004`), and 100-revision retention preserving original, latest 20, pinned, and referenced revisions (`OD-005`).
- Added `ADR-019-navigation3-framework.md` and documented mandatory Phase 1A SQLCipher/FTS runtime gates, unattended backup credential separation, and early Phase 1 portable recovery gate.
- Expanded JVM unit tests for resource limits, backup/trash/revision retention, and archive header/path validation.

## [0.1.0-phase0] - 2026-11-27
### Added
- Initialized native Kotlin + Jetpack Compose Android project (`minSdk = 29`, `compileSdk = 36`, `targetSdk = 36`).
- Created authoritative Phase 0 requirements, 82-feature traceability matrix, architecture/security/backup/testing contracts, 18 ADRs, Material 3 design system tokens, and Phase 0 feasibility spikes.
