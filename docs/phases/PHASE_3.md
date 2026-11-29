# Phase 3 — Reflections and Professional Learning (Consolidated)

**Version:** `v0.3.0-phase3`  
**Status:** `PHASE_3_IMPLEMENTATION_COMPLETE_DEVICE_VERIFICATION_PENDING` (`52/52` JVM tests, `12/12` emulator instrumented tests on `nexus_test` API 34, `assembleDebug`, and `lintDebug` passed; physical-device manual checks remain pending in `PHASE_3_DEVICE_CHECKLIST.md`).

## 1. Database Schema (`v5`) & Migration
- `ChronicleDatabase` bumped from `v4` to `v5` with exported `5.json` and explicit `MIGRATION_4_5`.
- Added `reflection_metadata`, `lessons`, `lesson_tag_cross_ref`, `decisions`, `decision_reviews`, `decision_tag_cross_ref`, `future_letters`, and `local_reminders`.

## 2. Reflections & System Templates (`F24`–`F28`)
- `ReflectionPeriodCalculator` uses local calendar dates (`DayOfWeek.MONDAY`–`SUNDAY` weeks, `YearMonth` leap-year months, `LocalDate(year, 1, 1)`–`12-31` years).
- `BuiltInReflectionTemplates` provides 4 periodic system templates (Daily, Weekly, Monthly, Annual) and 8 non-confidential Professional Reflection system templates (Training & Lecture, Field Visit, Meeting & Conversation, Leadership, Ethical, Project/Assignment, Mistake & Failure, Governance & Public Service).
- System templates are marked as system templates, usable offline, editable in the unified Markdown/Rich-Text editor, and duplicable into custom templates without altering existing reflections.

## 3. Lessons Library & Manual Extraction (`F29`–`F30`)
- `RoomLessonRepository` supports standalone lessons and manual extraction from `ReaderScreen` ("Extract Lesson"), retaining `sourceEntryId` + `sourceRevisionId` + optional excerpt.
- `lessons.sourceEntryId` uses `ON DELETE SET NULL` so trashing or deleting a source entry never silently destroys an independently saved lesson (and deleting a lesson never deletes its source entry).

## 4. Decision Journal & Scheduled Reviews (`F31`–`F32`)
- `RoomDecisionRepository` preserves original decision context, alternatives, chosen option, and rationale separately from later `DecisionReview` observations.
- Supports scheduling (`+7d`, `+30d`, `+90d`, `+6m`, `+1y`, custom date), rescheduling, cancelling, and completing multiple reviews per decision, plus a due/overdue/upcoming dashboard.

## 5. Future Letters & Local Reminder Scheduler (`F33`)
- `RoomFutureLetterRepository` implements `DRAFT`, `SEALED`, `AVAILABLE`, and `OPENED` states.
- Sealed letters are excluded from ordinary `JournalEntryDao` published feeds (`Today`, `Timeline`, etc.) until revealed or opened; deliberate early opening requires explicit confirmation and records `openedEarly = true`.
- `LocalReminderScheduler` + `ChronicleReminderWorker` schedule privacy-safe generic WorkManager notifications (`"A Chronicle decision review is due."`, `"A letter from your past is ready to open."`), reconcile on startup/restore/trash recovery, and never place journal/decision/letter content in WorkManager `Data` or notifications.
- *Limitation:* Future-letter sealing is an application-level experience, not cryptographic time-locking.

## 6. Portable Backup Compatibility
- Extended `ChroniclePortableArchive` and `EarlyBackupRestoreManager` with `"data/phase3_structured.json"` covering all Phase 3 entities and logical reminder definitions, while keeping Phase 1 and Phase 2 `.chronicle` backups backward-compatible and reconciling restored schedules via `reminderScheduler.reconcileAll()`.
