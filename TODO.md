# Chronicle — TODO & Backlog

## Current Phase (Phase 4 — v0.4.0-phase4)
- [x] Room Schema v6 + explicit `MIGRATION_5_6` + exported `6.json` (`excludeFromMemories`, `chronicle_search_fts`, timeline/stats indexes)
- [x] Implement `F34`–`F39`, `F41`–`F49` (Chronological timeline & calendar browsing, Milestone timeline, On This Day & random memory resurfacing with per-entry & global opt-out, unified FTS4 offline search & filters, writing activity heatmap, streaks, chapter & tag analytics)
- [x] Extend `.chronicle` portable backup & empty-destination recovery for `excludeFromMemories` and `memoriesEnabled`, rebuilding `chronicle_search_fts` on restore while preserving Phase 1–3 compatibility
- [x] Run `assembleDebug`, `testDebugUnitTest` (`57/57` passed), `lintDebug`, `connectedDebugAndroidTest` on `nexus_test` AVD API 34 (`15/15` passed, including 1k/10k/100k dataset benchmarks)
- [ ] Complete physical-device manual checks in [PHASE_4_DEVICE_CHECKLIST.md](docs/testing/PHASE_4_DEVICE_CHECKLIST.md), [PHASE_3_DEVICE_CHECKLIST.md](docs/testing/PHASE_3_DEVICE_CHECKLIST.md), and [PHASE_2_DEVICE_CHECKLIST.md](docs/testing/PHASE_2_DEVICE_CHECKLIST.md)

## Completed / Emulator-Verified Phases
- Phase 0 & Closeout (`v0.1.1-phase0`)
- Phase 1A (`v0.1.2-phase1a`, 33/33 JVM + 3/3 device tests passed on `CPH2745`)
- Phase 1B (`v0.1.3-phase1b`, 35/35 JVM + 5/5 device tests passed on `CPH2745`)
- Phase 1C (`v0.1.4-phase1c`, 44/44 JVM + 7/7 emulator tests passed on `nexus_test`)
- Phase 2 (`v0.2.0-phase2`, 48/48 JVM + 10/10 emulator tests passed on `nexus_test`)
- Phase 3 (`v0.3.0-phase3`, 52/52 JVM + 12/12 emulator tests passed on `nexus_test`)

## Consolidated Future Phases (Do Not Start Without Owner Authorisation)
- **Phase 5 (v0.6, combines 5A/5B/5C):** Exports (PDF/MD/TXT/JSON/CSV/HTML), yearbooks, memoirs, widget, reminders (`F50`–`F57`, `F76`–`F79`).
- **Phase 6A (v0.8):** Privacy and security (`F58`–`F63`).
- **Phase 6B (v0.9):** Complete backup, restoration and recovery testing (`F64`–`F73`).
- **Phase 7 (v1.0, combines all Phase 7 subphases):** Local-first AI summaries, reflection prompts, semantic search, final release (`F80`–`F82`).
