# ADR-003: Unified Journal Data Model

- **Status:** ACCEPTED
- **Context:** Chronicle supports standard entries, reflections, lessons, decisions, future letters, and milestones.
- **Decision:** All entry types share a single `journal_entries` table and UUID identity; structured types extend it via linked extension tables (`template_responses`, `lessons`, `decisions`, `future_letters`).
- **Alternatives Considered:** Separate independent tables per entry type.
- **Rationale:** Unifies timeline, search, chapters, tags, revisions, locks, and backups without duplicated queries.
- **Consequences:** Nullable extension joins for specialized views; cleaner FTS indexing.
- **Risks:** Schema must keep extension foreign keys consistent on restore/delete.
- **Dependencies:** Room, UUID identity contract.
- **Owner Approval:** Approved in master specification.
