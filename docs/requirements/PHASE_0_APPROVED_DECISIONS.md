# Chronicle — Phase 0 Approved Decisions Addendum

**Authority:** Approved by Product Owner on 2026-11-27  
**Precedence:** This addendum takes precedence over conflicting provisional defaults in `Chronicle_Product_Design_and_Technical_Specification.docx` (v1.0). The original specification document is not modified.

---

## 1. Approved Owner Decisions (`OD-001`–`OD-012`)

| ID | Subject | Approved Decision | Superseded Proposal(s) | Approval Status |
|---|---|---|---|---|
| `OD-001` | Attachment size limits | **50 MiB** photo, **100 MiB** document, **250 MiB** audio (per attachment, binary IEC) | Provisional Phase 0 proposals | `APPROVED_BY_OWNER` |
| `OD-002` | Expanded archive limits | **16 GiB** & **100,000 files** default; controlled advanced mode up to **128 GiB** & **500,000 files** | Fixed 16 GiB ceiling | `APPROVED_BY_OWNER` |
| `OD-003` | Scheduled backup retention | **3 daily, 2 weekly, 1 monthly** (overlap permitted; unchanged-data skip; manual & safety backups protected) | 7 daily / 4 weekly / 12 monthly; 7/2/3 | `APPROVED_BY_OWNER` |
| `OD-004` | Trash retention | **30 days** default, configurable (measured from trash timestamp; archived entries exempt) | Provisional 30-day proposal | `APPROVED_BY_OWNER` |
| `OD-005` | Revision retention | **100 revisions per entry**; preserve original published revision, latest 20 revisions, and pinned revisions | Unpinned-only 100 cap | `APPROVED_BY_OWNER` |
| `OD-006` | Forgotten PIN recovery | Hierarchy: (1) Existing PIN, (2) Previously authorised strong biometric recovery, (3) Portable encrypted backup, (4) Explicit destructive reset last | Wipe-and-restore-only | `APPROVED_BY_OWNER` |
| `OD-007` | Locked entry protection | Device-key encryption at rest + fresh authentication gate + strict derived-data access controls | Provisional Phase 0 proposal | `APPROVED_BY_OWNER` |
| `OD-008` | Offline transcription | Multilingual Whisper direction approved; final runtime (`whisper.cpp` / ONNX / etc.) selected in Phase 2C | Provisional runtime proposal | `APPROVED_BY_OWNER` |
| `OD-009` | Transcription languages | **English** and **Hindi** initially validated; mixed Hinglish best-effort; additional languages capability-gated & labelled | Strict EN/HI-only restriction | `APPROVED_BY_OWNER` |
| `OD-010` | AI model storage | **4 GiB soft storage cap** (warn + explicit consent to exceed; models excluded from backups) | Hard/ambiguous 4 GiB cap | `APPROVED_BY_OWNER` |
| `OD-011` | Minimum Android version | **Android 10 / API 29** (`minSdk = 29`) with capability gating | Provisional API 29 | `APPROVED_BY_OWNER` |
| `OD-012` | Production application ID | **`com.chronicle.journal`** (app name remains `Chronicle`) | `com.example.chronicle` | `APPROVED_BY_OWNER` |

---

## 2. Consolidated Engineering Safeguards & Future Gates
1. **Navigation 3 Retained (`ADR-019`):** `androidx.navigation3` (`1.0.1`) is retained as the navigation framework; primary destinations remain `Today`, `Timeline`, `Create`, `Chapters`, `Library`.
2. **Mandatory Phase 1A SQLCipher Runtime Gate:** Phase 1A must verify SQLCipher DB creation, reopening, wrong-key rejection, sidecar/WAL inspection, Room transactions, migrations, FTS (`unicode61` EN/HI), and Keystore wrapping on Android runtime with fail-closed behaviour (never fall back to plaintext).
3. **Foundational Encryption in Phase 1A:** Phase 1A must store drafts and entries encrypted from day one (never plaintext-first).
4. **Basic Portable Recovery Before Real-World Phase 1 Use:** Before Phase 1 is accepted for personal data, a minimal verified `.chronicle` backup/restore path covering Phase 1 records must be operational (constrained to non-destructive/empty destination if merge UI is not yet ready).
5. **Production Streaming Backup & Unattended Credential Contract:** Phase 6B must implement bounded-memory streaming AEAD with chunk identity/ordering authentication and Keystore-protected unattended backup credentials (never raw passwords in prefs/DataStore/logs/WorkManager), allowing scheduled backups while UI is locked without unlocking UI or leaking to AI/exports.
