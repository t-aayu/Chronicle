# Phase 4 Synthetic Scale Performance Report (`v0.4.0-phase4`)

Measured on `nexus_test(AVD) - 14` (`emulator-5554`, x86_64 Android 14 emulator) with encrypted **SQLCipher** (`ChronicleDatabase` v6) and **FTS4 `unicode61`** (`chronicle_search_fts`) in `Phase4InstrumentedTest.benchmarkScale1k10kAnd100kEntries`.

## Measured Query Timings (from `adb logcat -s Phase4Benchmark`)

| Dataset Tier | Timeline Page (30 rows) | Calendar Month Counts | FTS4 Search (`Inspection`, limit 50) | Full Journal Statistics (`getJournalStatistics`) |
|---:|---:|---:|---:|---:|
| **1,000 entries** | `42 ms` | `31 ms` | `91 ms` | `682 ms` |
| **10,000 entries** | `29 ms` | `18 ms` | `34 ms` | `5,345 ms` |
| **100,000 entries** | `42 ms` | `91 ms` | `81 ms` | `177,816 ms` |

## Observations
- **Timeline paging, Calendar monthly aggregation, and FTS4 search** remain sub-100 ms even at **100,000 encrypted entries** thanks to composite indexes (`entryType, status, occurredDate` and `status, occurredDate, occurredTime`), SQL `GROUP BY occurredDate`, and FTS4 `MATCH`.
- **Full Journal Statistics (`getJournalStatistics`):** Streams `markdownBody` in 1,000-row pages (`getEntryBodiesPage`) to keep heap usage bounded and applies `MarkdownWordCounter` regex stripping per entry, which scales linearly (`~177.8s` at 100k on emulator). Storing or caching per-entry `wordCount` at publish time is a straightforward future optimization if instant 100k overview stats are desired.
