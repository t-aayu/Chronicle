# ADR-011: Restoration Idempotency

- **Status:** ACCEPTED
- **Context:** Users may re-import the same `.chronicle` backup multiple times.
- **Decision:** Importing a record with the same UUID and identical canonical content is a no-op; divergent UUIDs produce deterministic conflict mappings (`uuid_conflict_<archiveShortId>`).
- **Alternatives Considered:** Always creating duplicate copies on import.
- **Rationale:** Ensures repeated imports do not pollute the journal with duplicates.
- **Consequences:** Requires canonical content hashing/comparison per entity.
- **Risks:** False divergence if timestamps/formatting differ; mitigated by canonical field comparison.
- **Dependencies:** `RESTORE_CONTRACT.md`.
- **Owner Approval:** Approved in master specification.
