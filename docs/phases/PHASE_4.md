# Phase 4: Memories, Search and Analytics (`v0.4.0-phase4`)

## Summary
Phase 4 was implemented as one consolidated development task combining former Phases 4A (Timeline, Calendar & Memories), 4B (Offline FTS Search & Filters), and 4C (Local Writing Activity & Analytics).

## Implemented Features (`F34`–`F39`, `F41`–`F49`)
- **Chronological & Milestone Timelines (`F34`, `F37`):** `TimelineAndCalendarViews.kt` + `MilestonesScreen` with newest/oldest sorting, occurrence-date grouping, incremental paging (30 entries/page), space filter, and chapter filter.
- **Calendar Browsing (`F35`):** Monthly Mon–Sun grid backed by SQL `GROUP BY occurredDate` counts, selected-date entry list, `Today` jump, and `New Entry` preselecting the chosen date.
- **Memories & Opt-Out (`F36`, `F38`, `F39`):** Compact `On This Day` card (hidden when empty, exact Feb 29 leap-day policy), optional `Rediscover a memory` with recent-resurfacing avoidance, per-entry `excludeFromMemories` toggle in `ReaderScreen` (without creating content revisions), and global `memoriesEnabled` toggle in `SettingsScreen`.
- **Offline Full-Text Search & Filters (`F41`–`F44`):** `SearchScreen` with 250ms debounced query, `FtsQuerySanitizer`, unified filter bottom sheet (space, entry types, chapter + subchapters, collection, category, tags with Match Any/Match All, date presets, favourites, bookmarks, photos/audio/docs, include archived), and removable active filter chips.
- **Analytics & Insights (`F45`–`F49`):** `StatisticsScreen` with yearly writing-activity heatmap (`publishedAtUtc`), calm streaks, Markdown-stripped word counts, Personal vs Professional & entry-type breakdowns, unique media counts, deduplicated `ChapterStatistics`, and tappable Tag & Category analytics.

## Database & Backup Compatibility
- Room schema bumped to `v6` (`MIGRATION_5_6`, exported `6.json`).
- `.chronicle` portable backup updated to export/restore `excludeFromMemories` and `memoriesEnabled` with backward-compatible defaults for Phase 1–3 archives, and rebuild `chronicle_search_fts` after restore.
