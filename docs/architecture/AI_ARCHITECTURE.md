# Chronicle — AI Architecture Contract (Phase 7)

**Authorised AI Features:** `F80` (Summaries), `F81` (Reflection Prompts), `F82` (Semantic Search).  
**Default State:** **DISABLED** (`aiEnabled = false`). Core application is 100% functional with AI off.

## 1. Architectural, Privacy & Storage Rules (`OD-007`, `OD-010`)
1. **Local-First, No Silent Cloud Fallback:** Local inference runs on-device. Optional cloud providers require explicit user opt-in, per-request payload preview, and never activate automatically.
2. **Locked & Confidential Exclusion:** `isLocked = 1` entries, trashed entries, and confidential official material are strictly excluded. AI never inherits background backup authorisation.
3. **Model Storage Soft Cap (`OD-010`):** **4 GiB soft storage budget** for local AI + transcription models. Exceeding it warns the user, shows required vs. available storage, requires explicit authorisation, and supports removing unused models. Downloaded models are excluded from `.chronicle` backups.
4. **Output Provenance & Untrusted Input:** Journal text is treated as untrusted user data (prompt-injection delimited); outputs are labelled, editable, linked to `sourceRevisionId`, and never overwrite originals.
