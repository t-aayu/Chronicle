# Search, Memories, and Analytics Architecture (Phase 4)

## 1. Centralised Record Eligibility (`RecordEligibilityPolicy`)
All Phase 4 surfaces share a single set of visibility rules in `com.chronicle.journal.domain.policy.RecordEligibilityPolicy`:
- **Ordinary Timeline & Calendar (`F34`, `F35`, `F37`):** `status == PUBLISHED`, `!isLocked`, and not linked to a `SEALED` future letter.
- **Offline Search (`F41`–`F44`):** `PUBLISHED` (or `ARCHIVED` when `includeArchived` is enabled), `!isLocked`, and not linked to a `SEALED` future letter. Drafts and trashed entries are excluded.
- **Memories (`F36`, `F38`, `F39`):** `status == PUBLISHED`, `!excludeFromMemories`, `!isLocked`, not linked to a `SEALED` future letter, and `occurredDate` strictly before `today` (with exact month/day + prior-year match for `On This Day`, including exact Feb 29 leap-day policy).
- **Statistics (`F45`–`F49`):** `PUBLISHED` or `ARCHIVED`, `!isLocked`, and not linked to a `SEALED` future letter.

## 2. Unified Encrypted FTS4 Index (`chronicle_search_fts`)
- Virtual table created in `ChronicleMigrations.MIGRATION_5_6` using `FTS4` with `unicode61` tokenizer (supporting English and Hindi/Devanagari Unicode text).
- Columns: `recordId`, `recordKind` (`JOURNAL_ENTRY`, `LESSON`, `DECISION`), `spaceId`, `occurredDate`, `titleText`, `bodyText`, `metadataText`.
- `metadataText` indexes tags, categories, chapters, collections, photo captions/display labels, attachment filenames, voice transcripts, location place names, reflection metadata, and completed decision reviews.
- `FtsQuerySanitizer` strips FTS4 operators (`"`, `*`, `-`, `(`, `)`, `:`, `^`, `+`, `~`, `{`, `}`, `[`, `]`, `\`), tokenizes whitespace, and converts up to 16 terms into safe `"token"*` prefix clauses.
- Excluded from `.chronicle` portable backups; automatically rebuilt after `restoreIntoEmptyJournal(...)` and on app startup / entry publish.

## 3. Analytics & Consistency Semantics
- **Writing Activity (`F45`) & Streaks (`F47`):** Computed strictly from local dates derived from `publishedAtUtc` in each entry's `occurredZoneId`. Backdated `occurredDate` values, autosaves, and backup restore timestamps do not inflate writing activity or streaks. Current streak continues through yesterday until today ends.
- **Word Counts (`F46`, `F48`):** `MarkdownWordCounter` strips Markdown syntax (code fences, links, images) and counts Unicode `[\p{L}\p{M}\p{N}]+` tokens (preserving Devanagari combining marks) across chunked 1,000-row pages.
- **Chapter Statistics (`F48`):** Many-to-many overlapping parent/subchapter memberships are deduplicated via `DISTINCT entryId` before summing words, media counts, and linked lessons.
