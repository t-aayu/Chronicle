# ADR-002: Offline-First Operation & Zero Mandatory Cloud

- **Status:** ACCEPTED
- **Context:** Chronicle must preserve personal and professional reflections over decades without institutional or cloud lock-in.
- **Decision:** All core journaling, media, search, analytics, export, and backup features operate 100% offline with no mandatory user account or network dependency.
- **Alternatives Considered:** Cloud-first sync backend or mandatory Google Sign-In.
- **Rationale:** Eliminates server shutdown risk, subscription lock-in, and third-party data exposure.
- **Consequences:** Cross-device sync is user-controlled via portable `.chronicle` archives and optional FolderSync.
- **Risks:** Device loss without user backup; mitigated by prominent backup reminders and scheduled local backups.
- **Dependencies:** Room, WorkManager, SAF.
- **Owner Approval:** Binding defaults #1, #2, #17, #18.
