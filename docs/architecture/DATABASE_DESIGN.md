# Chronicle — Database Architecture and Data Contracts

**Authoritative Store:** Room (SQLite) encrypted at rest via SQLCipher (`net.zetetic:sqlcipher-android`)  
**Approved `minSdk`:** API 29 (Android 10) (`OD-011`)  
**Migration Policy:** Explicit Room schema versions, exported JSON schema snapshots, automated migration tests. **Destructive migration fallback is strictly prohibited.**

---

## 1. Design Principles & Phase 1A Gate
1. **Unified Journal Model:** All entry types (`STANDARD`, `DAILY_REFLECTION`, `WEEKLY_REFLECTION`, `MONTHLY_REFLECTION`, `ANNUAL_REFLECTION`, `PROFESSIONAL_REFLECTION`, `LESSON`, `DECISION`, `FUTURE_LETTER`, `MILESTONE`) share `journal_entries` and stable UUIDs.
2. **Encrypted from Phase 1A:** Production Room entities and drafts must be encrypted at rest from Phase 1A onward, gated by runtime SQLCipher + encrypted FTS verification on Android.

## 2. Core Entities (25 Required Contracts)
- `JournalEntry` (`journal_entries`): `id` (UUID), `title`, `markdownBody`, `entryType`, `spaceId`, `occurredDate`, `occurredTime`, `occurredZoneId`, `createdAtUtc`, `updatedAtUtc`, `publishedAtUtc`, `archivedAtUtc`, `deletedAtUtc`, `status` (`DRAFT`/`PUBLISHED`/`ARCHIVED`/`TRASHED`), `currentRevisionId`, `templateId`, `templateVersion`, `isFavorite`, `isBookmarked`, `isLocked`, `excludeFromMemories`, `isImported`.
- `JournalDraft` (`journal_drafts`): Separate working copy (`id`, `entryId`, `title`, `markdownBody`, `entryType`, `spaceId`, `occurredDate`, `occurredTime`, `occurredZoneId`, `templateId`, `templateVersion`, `updatedAtUtc`).
- `EntryRevision` (`entry_revisions`): Immutable snapshot (`id`, `entryId`, `parentRevisionId`, `revisionNumber`, `titleSnapshot`, `markdownSnapshot`, `isOriginalPublished`, `isPinned`, `createdAtUtc`, `changeSummary`). Governed by `OD-005` (100 revisions/entry default; preserves original published, latest 20, pinned, and referenced revisions).
- `JournalSpace`, `Chapter` (cycle-free hierarchy, overlapping dates), `Collection`, `Tag`, `Category`, `JournalTemplate`, `TemplateVersion`, `TemplateResponse`, `Attachment`, `AudioBookmark`, `Lesson`, `Decision`, `DecisionReview`, `FutureLetter`, `LocationMetadata`, `Reminder`, `BackupHistory`, `RestoreConflict`, and composite junctions `EntryChapterCrossRef`, `EntryCollectionCrossRef`, `EntryTagCrossRef`, `EntryAttachmentCrossRef`.

## 3. Lifecycle & Trash Retention (`OD-004`)
- Trash retention default is **30 days** (configurable: 7 / 30 / 90 days / manual only), measured from `deletedAtUtc`. Archived entries are exempt from trash expiry.
- Permanent deletion respects shared attachment and revision references before removing orphaned media and derived FTS/embedding records.
