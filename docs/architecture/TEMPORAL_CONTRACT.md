# Chronicle — Temporal & Date Semantics Contract

## 1. Distinct Temporal Concepts
Chronicle strictly separates **when an event happened** from **when it was recorded or modified**:

| Concept | `java.time` Type | Storage Representation | Mutability |
|---|---|---|---|
| Date of occurrence | `LocalDate` + optional `LocalTime` + `ZoneId` | ISO-8601 `TEXT` (`YYYY-MM-DD`, optional `HH:mm:ss`, IANA zone) | User-editable (backdating) |
| Date of entry creation | `Instant` (UTC) | Epoch millis `INTEGER` or ISO-8601 UTC | Immutable after creation |
| Date of modification | `Instant` (UTC) | Epoch millis `INTEGER` | Updated on user edit |
| Date of publication | `Instant` (UTC) | Epoch millis `INTEGER` (nullable) | Set on first `DRAFT -> PUBLISHED` |
| Date of revision | `Instant` (UTC) | Epoch millis `INTEGER` | Immutable per `EntryRevision` |
| Date of archival | `Instant` (UTC) | Epoch millis `INTEGER` (nullable) | Set on `-> ARCHIVED` |
| Date of deletion (trash) | `Instant` (UTC) | Epoch millis `INTEGER` (nullable) | Set on `-> TRASHED` |
| Reminder due date | `LocalDateTime` + `ZoneId` | ISO-8601 + IANA zone | User-editable |
| Letter reveal date | `LocalDate` + `ZoneId` | ISO-8601 `YYYY-MM-DD` + IANA zone | User-editable before reveal |

## 2. Mandatory Behavioural Rules
1. **Backdating:** Changing `occurredDate` / `occurredTime` must **never** alter `createdAtUtc` or `updatedAtUtc` (except updating `updatedAtUtc` to the current clock time of the edit). Backdated entries do not automatically receive current GPS location.
2. **Multiple Entries per Day:** `occurredDate` is non-unique; any number of entries may share the same local calendar date.
3. **Chapter Membership:** Chapters have optional descriptive `startDate` / `endDate`, but entry membership is governed by explicit `EntryChapterCrossRef` links, not date-boundary inference.
4. **Timeline & Calendar:** Ordered and grouped by `occurredDate` (and `occurredTime` descending/ascending, with `null` time ordered deterministically).
5. **On This Day (F36):** Matches `(occurredDate.month, occurredDate.dayOfMonth)` in the entry's recorded local calendar date against the device's current local date, for prior years only (`occurredDate.year < today.year`).
6. **Writing Streaks (F45, F47):** Computed from distinct **local writing dates** of non-imported (`isImported = false`) user-authored creation/publication activity. Backup imports must **never** artificially inflate writing streaks.

## 3. Edge Cases
- **February 29 (Leap Day) Anniversaries:**
  - Entries occurred on Feb 29 appear on Feb 29 in leap years.
  - In non-leap years, Feb 29 entries surface on **February 28** (labelled clearly as a Feb 29 leap-day memory) so they are never silently lost for 3 out of 4 years. *(Documented policy; configurable if owner prefers March 1.)*
- **Date-Only Entries:** Entries without a specific time store `occurredTime = null` (never fabricated `00:00:00` or `12:00:00`).
- **Time-Zone & DST Changes:** Reminders and Future Letters store `ZoneId` + local wall-clock date/time and recompute `Instant` via `ZonedDateTime.of(localDateTime, zoneId)` when the device timezone changes (`ACTION_TIMEZONE_CHANGED` / `ACTION_TIME_CHANGED`).
- **Testability:** All domain/data logic uses an injectable `ClockProvider` (`clock: Clock`, `zoneId: ZoneId`)—never `Instant.now()` or `LocalDate.now()` directly.
