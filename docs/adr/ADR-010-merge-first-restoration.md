# ADR-010: Merge-First Restoration

- **Status:** ACCEPTED
- **Context:** Users restoring a backup onto an active device risk losing newer local entries if replacement is the default.
- **Decision:** Merge restoration is the default; full replacement requires explicit selection, a verified safety backup, and double confirmation.
- **Alternatives Considered:** Replace-by-default restoration.
- **Rationale:** Prevents accidental data loss during cross-device sync or partial recovery.
- **Consequences:** Requires deterministic conflict detection and relationship remapping.
- **Risks:** Complex multi-entity merge bugs; mitigated by staging + preview + automated tests.
- **Dependencies:** `RESTORE_CONTRACT.md`.
- **Owner Approval:** Binding defaults #7, #8.
