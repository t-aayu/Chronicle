# Chronicle — Owner Decisions Register

**Approved owner decisions:** 12 (`OD-001`–`OD-012`)  
**Unresolved owner decisions:** 0

> All 12 Phase 0 owner decisions were reviewed and approved on 2026-11-27. See [PHASE_0_APPROVED_DECISIONS.md](PHASE_0_APPROVED_DECISIONS.md) for the consolidated addendum. Scheduled engineering validations (e.g., Phase 1A SQLCipher runtime gate, Phase 2C Whisper runtime selection, Phase 6D cross-device recovery, 100k benchmarks) are tracked in `TODO.md` and `docs/phases/`.

---

## OD-001: Final Attachment Size Limits
- **Original Proposal:** Photo 50 MiB, Document 100 MiB, Audio 250 MiB per attachment.
- **Final Approved Decision:** **50 MiB** photographs, **100 MiB** documents, **250 MiB** audio recordings (per-attachment limits in binary IEC units; never per-entry combined limit).
- **Approval Status:** `APPROVED_BY_OWNER`
- **Affected Contracts:** `RESOURCE_LIMITS.md`, `MEDIA_STORAGE.md`, `BACKUP_FORMAT.md`, `RESTORE_CONTRACT.md`, `ResourceLimits.kt`.
- **Affected Phases:** Phase 1C, Phase 2A, Phase 2B, Phase 6B/6C.

## OD-002: Expanded Archive Limits, File Count, and Compression Ratio
- **Original Proposal:** Fixed 16 GiB expanded archive ceiling, 100,000 files, 100:1 text / 10:1 media ratio.
- **Final Approved Decision:** **16 GiB** & **100,000 files** default; **controlled advanced mode** up to **128 GiB** & **500,000 files** (requiring explicit user authorisation, storage preflight, and full security checks). Compression ratios (100:1 text, 10:1 media) are scrutiny warning triggers, not unconditional proof of malice.
- **Approval Status:** `APPROVED_BY_OWNER`
- **Affected Contracts:** `RESOURCE_LIMITS.md`, `BACKUP_FORMAT.md`, `RESTORE_CONTRACT.md`, `BACKUP_POLICY.md`, `ResourceLimits.kt`, `ChronicleArchiveContract.kt`.
- **Affected Phases:** Phase 6B, Phase 6C.

## OD-003: Automatic Backup Retention Defaults
- **Original Proposal:** 7 daily / 4 weekly / 12 monthly (and earlier 7/2/3).
- **Final Approved Decision:** **3 daily, 2 weekly, 1 monthly** verified scheduled backups (independent configurable categories; overlap permitted; unchanged-data skip; manual and pre-restore safety backups protected from scheduled pruning).
- **Approval Status:** `APPROVED_BY_OWNER`
- **Affected Contracts:** `BACKUP_POLICY.md`, `RESOURCE_LIMITS.md`, `RESTORE_CONTRACT.md`, `RetentionPolicies.kt`.
- **Affected Phases:** Phase 6B, Phase 6C.

## OD-004: Trash Retention Period
- **Original Proposal:** 30 days default, configurable.
- **Final Approved Decision:** **30 days** default, configurable (measured from trash timestamp; archived entries exempt).
- **Approval Status:** `APPROVED_BY_OWNER`
- **Affected Contracts:** `DATABASE_DESIGN.md`, `RESOURCE_LIMITS.md`, `RESTORE_CONTRACT.md`, `RetentionPolicies.kt`.
- **Affected Phases:** Phase 1B, Phase 6C.

## OD-005: Revision History Retention Policy
- **Original Proposal:** 100 revisions per entry, keeping initial + latest 20.
- **Final Approved Decision:** **100 revisions per entry**, preserving **original published revision**, **latest 20 revisions**, and **explicitly pinned revisions** (pinned revisions may cause total to exceed 100; referenced revisions protected).
- **Approval Status:** `APPROVED_BY_OWNER`
- **Affected Contracts:** `DATABASE_DESIGN.md`, `EDITOR_CONTRACT.md`, `RESOURCE_LIMITS.md`, `BACKUP_FORMAT.md`, `RESTORE_CONTRACT.md`, `RetentionPolicies.kt`.
- **Affected Phases:** Phase 1B, Phase 3B/3C, Phase 6B/6C.

## OD-006: Forgotten PIN Recovery Behaviour
- **Original Proposal:** Wipe local data and restore from `.chronicle` backup only.
- **Final Approved Decision:** Recovery hierarchy: (1) Existing PIN, (2) Previously authorised strong biometric recovery (Keystore-backed, fresh auth), (3) Portable encrypted backup recovery (independent password), (4) Explicit destructive reset as last resort.
- **Approval Status:** `APPROVED_BY_OWNER`
- **Affected Contracts:** `AUTHENTICATION_CONTRACT.md`, `ENCRYPTION_ARCHITECTURE.md`, `THREAT_MODEL.md`, `ADR-006`.
- **Affected Phases:** Phase 6A.

## OD-007: Individually Locked Entry Protection Level
- **Original Proposal:** Device-key at-rest encryption + fresh auth gate + zero derived leakage.
- **Final Approved Decision:** **Device-key encryption at rest + fresh authentication gate + strict derived-data access controls** across all repositories and surfaces (not advertised as independent per-entry cryptographic isolation).
- **Approval Status:** `APPROVED_BY_OWNER`
- **Affected Contracts:** `AUTHENTICATION_CONTRACT.md`, `THREAT_MODEL.md`, `SEARCH_AND_ANALYTICS.md`, `AI_ARCHITECTURE.md`, `EXPORT_FORMATS.md`, `BACKUP_FORMAT.md`.
- **Affected Phases:** Phase 1A, Phase 4, Phase 5, Phase 6A, Phase 7.

## OD-008: Offline Transcription Architecture
- **Original Proposal:** Downloadable multilingual Whisper (`whisper.cpp` / ONNX).
- **Final Approved Decision:** **Multilingual Whisper-based direction approved.** Final inference runtime (`whisper.cpp`, ONNX, etc.) will be selected and validated on device during **Phase 2C**.
- **Approval Status:** `APPROVED_BY_OWNER`
- **Affected Contracts:** `TRANSCRIPTION.md`, `ADR-014`.
- **Affected Phases:** Phase 2C (final runtime validation).

## OD-009: Transcription Languages
- **Original Proposal:** English and Hindi only for v0.3/v1.0.
- **Final Approved Decision:** **English and Hindi** initially supported and validated (mixed English-Hindi best-effort); additional languages capability-gated and accurately labelled (`Supported and validated` / `Available but experimental` / `Unsupported`).
- **Approval Status:** `APPROVED_BY_OWNER`
- **Affected Contracts:** `TRANSCRIPTION.md`, `ADR-014`.
- **Affected Phases:** Phase 2C.

## OD-010: Local AI Model Storage Limits
- **Original Proposal:** 4 GiB soft cap.
- **Final Approved Decision:** **4 GiB soft storage cap** (warn + require explicit authorisation to exceed; allow model removal; models excluded from `.chronicle` backups).
- **Approval Status:** `APPROVED_BY_OWNER`
- **Affected Contracts:** `AI_ARCHITECTURE.md`, `RESOURCE_LIMITS.md`, `BACKUP_FORMAT.md`, `ResourceLimits.kt`, `ADR-015`.
- **Affected Phases:** Phase 7A–7C.

## OD-011: Final Android Minimum SDK
- **Original Proposal:** Android 10 / API 29 with capability gating.
- **Final Approved Decision:** **Android 10 / API 29** (`minSdk = 29`).
- **Approval Status:** `APPROVED_BY_OWNER`
- **Affected Contracts:** `app/build.gradle.kts`, `ADR-016`, `README.md`.
- **Affected Phases:** All phases (0–7).

## OD-012: Production Application Identity
- **Original Proposal:** Replace `com.example.chronicle` with permanent reverse-domain ID.
- **Final Approved Decision:** **`com.chronicle.journal`** (displayed app name remains `Chronicle`).
- **Approval Status:** `APPROVED_BY_OWNER`
- **Affected Contracts:** `app/build.gradle.kts`, all Kotlin source/test packages, documentation.
- **Affected Phases:** Phase 0 closeout (completed).
