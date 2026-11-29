# Chronicle — Officer's Journal: Approved Product Scope

**Specification Authority:** `Chronicle_Product_Design_and_Technical_Specification.docx` (Version 1.0, 27 November 2026)  
**Authorised Feature Count:** 82 (`F01`–`F82`)  
**Authorised Implementation Phases:** Phase 0 through Phase 7

---

## 1. The 18 Binding Engineering Defaults

The following 18 approved engineering defaults from the master specification are preserved verbatim and are binding across all phases:

1. Offline-first architecture.
2. No mandatory user account.
3. Single Gradle application module initially.
4. Markdown as the canonical journal format.
5. Encrypted database and attachments from early phases.
6. Portable password-protected backups.
7. Merge restoration as the default restoration mode.
8. Full replacement restoration with double confirmation.
9. FolderSync-compatible local backups.
10. No direct Google Drive API integration.
11. Local-first hybrid AI architecture.
12. AI disabled until explicitly enabled.
13. No continuous background location tracking.
14. English and Hindi as initial transcription priorities.
15. Android 10+ as the provisional minimum supported version.
16. Eight implementation phases, numbered Phase 0 through Phase 7.
17. Independent operation without MyOS, NexusOS or other companion applications.
18. No external analytics or telemetry, and no confidential government records stored in the personal journal.

---

## 2. Explicitly Excluded Functionality

The following functionality is **explicitly excluded** and must not be introduced without formal owner approval:

- Direct Google Drive API integration.
- Mandatory cloud accounts.
- Mandatory internet connectivity.
- Subscription infrastructure.
- Advertisements.
- External analytics SDKs.
- Continuous background location tracking.
- Automatic cloud transcription fallback.
- Attachment OCR search.
- Mood and emotion tracking.
- Quick Settings capture tile.
- Companion application integrations (MyOS, NexusOS, etc.).
- Standalone related-entry recommendation engine.
- Social networking functionality.
- Multi-user collaboration.
- Unapproved cloud synchronisation services.

---

## 3. Implementation Roadmap Contract

| Phase | Scope | Approved Feature IDs | Count | Target Release |
|---|---|---|---|---|
| Phase 0 | Product and engineering foundation | Foundational contracts only | 0 | v0.1 |
| Phase 1 | Core journal and life chapters | F01–F16, F74–F75 | 18 | v0.2 |
| Phase 2 | Media, attachments and capture | F17–F23, F40 | 8 | v0.3 |
| Phase 3 | Reflections and professional learning | F24–F33 | 10 | v0.4 |
| Phase 4 | Memories, search and analytics | F34–F39, F41–F49 | 15 | v0.5 |
| Phase 5 | Export, memoirs and Android experience | F50–F57, F76–F79 | 12 | v0.6 |
| Phase 6 | Privacy, security and data preservation | F58–F73 | 16 | v0.9 |
| Phase 7 | Artificial intelligence and final release | F80–F82 | 3 | v1.0 |
| **Total** | | **F01–F82** | **82** | |

### Subphase Divisions
- **Phase 1:** 1A (Shell & Journal Editor: F01–F05, F07, F74–F75), 1B (Lifecycle: F06, F08–F10), 1C (Life Organisation: F11–F16). *Early Safety Gate before real-world personal data.*
- **Phase 2:** 2A (Photos & Documents: F17, F18, F21, F22), 2B (Voice Journals: F19–F20), 2C (Speech & Location: F23, F40).
- **Phase 3:** 3A (Reflections: F24–F28), 3B (Lessons Library: F29–F30), 3C (Decisions & Letters: F31–F33).
- **Phase 4:** 4A (Timeline & Memories: F34–F39), 4B (Offline Search: F41–F44), 4C (Analytics: F45–F49).
- **Phase 5:** 5A (Export Engine: F50–F51, F54–F57), 5B (Yearbooks & Memoirs: F52–F53), 5C (Native Experience: F76–F79).
- **Phase 6:** 6A (Security Hardening: F58–F63), 6B (Backup Engine: F64–F68), 6C (Restore Engine: F69–F73), 6D (Recovery Testing).
- **Phase 7:** 7A (AI Infrastructure), 7B (Summaries & Prompts: F80–F81), 7C (Semantic Search: F82), 7D (Release).
