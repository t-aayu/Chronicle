# Phase 3 Physical-Device Verification Checklist

Complete on a physical Android device using disposable synthetic records:

- [ ] Upgrade from Phase 2 (`v0.2.0-phase2`) without clearing app data; verify existing entries, photos, audio, documents, and locations survive `MIGRATION_4_5`.
- [ ] **F24–F27:** Create Daily, Weekly, Monthly, and Annual reflections; verify period navigation, entry counts, draft resume, and multiple reflections per period.
- [ ] **F28:** Open built-in Professional Reflection templates, verify `System Template` label and non-confidential reminder, use one in Editor, and duplicate one into Custom Templates.
- [ ] **F29 / F30:** Create a standalone lesson, extract a lesson from Reader (`Extract Lesson`), verify tags/category/favourite, and trash/delete the source entry verifying the lesson survives independently.
- [ ] **F31 / F32:** Create a decision with alternatives and original reasoning; schedule `+7d`/`+30d`/custom reviews; reschedule, cancel, and complete a review; verify original reasoning remains unchanged.
- [ ] **F33:** Create and seal a Future Letter; verify its body is hidden from Today, Timeline, and notifications; test early-opening confirmation; verify reveal-date availability.
- [ ] **Notifications:** Verify `POST_NOTIFICATIONS` is requested contextually, privacy-safe generic notification text appears without leaking details, and denying permission still allows full in-app usage.
- [ ] **Backup & Recovery:** Export `.chronicle` backup including Phase 3 records, restore into an empty secondary installation, and verify reminders/due states reconstruct without duplicate notifications.
- [ ] Verify Light/Dark theme consistency and TalkBack accessibility.
