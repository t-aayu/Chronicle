# ADR-018: Testing and Non-Destructive Migration Strategy

- **Status:** ACCEPTED
- **Context:** Chronicle must preserve user data across decades of schema updates.
- **Decision:** Export Room JSON schemas for every version, write `MigrationTestHelper` tests for every `n -> n+1` step, prohibit `fallbackToDestructiveMigration()`, and classify all test results honestly (`EXECUTED_PASSED`, `NOT_EXECUTED`, `REQUIRES_PHYSICAL_DEVICE`).
- **Alternatives Considered:** Destructive fallback during early phases.
- **Rationale:** Prevents silent data loss even during early development.
- **Consequences:** Every schema change requires a migration script and test.
- **Risks:** Slightly slower schema iteration; well worth the data-safety guarantee.
- **Dependencies:** Room Testing, JUnit, Coroutines Test.
- **Owner Approval:** Approved in master specification.
