# Phase 4 Physical-Device Verification Checklist (`v0.4.0-phase4`)

Status: `NOT_RUN` on physical hardware (emulator instrumented tests `15/15` passed on `nexus_test` AVD API 34).

1. [ ] **Timeline & Calendar (`F34`, `F35`, `F37`):** Verify smooth scrolling, newest/oldest sort toggle, monthly calendar counts, `Today` jump, and `New Entry` preselected date on a physical device.
2. [ ] **Memories & Opt-Out (`F36`, `F38`, `F39`):** Verify `On This Day` card, `Rediscover a memory` rotation, `Exclude from Memories` in `ReaderScreen`, and `SettingsScreen` global toggle.
3. [ ] **Offline Search & Filters (`F41`–`F44`):** Enable Airplane Mode and verify English & Hindi search across entries, captions, transcripts, lessons, and decisions, plus multi-filter sheet and removable chips.
4. [ ] **Analytics & Heatmaps (`F45`–`F49`):** Verify yearly heatmap scrolling, streaks, chapter statistics card in `ChapterDetailScreen`, and tapping a tag/category in `StatisticsScreen`.
5. [ ] **Carried-Forward Checks:** Physical-device Whisper ONNX inference (Phase 2) and notification delivery / reboot persistence (Phase 3).
