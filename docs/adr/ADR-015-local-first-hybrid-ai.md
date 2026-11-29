# ADR-015: Local-First Hybrid AI Architecture (Disabled by Default)

- **Status:** ACCEPTED
- **Context:** Phase 7 adds optional AI summaries (F80), reflection prompts (F81), and semantic search (F82).
- **Decision:** AI is disabled by default; provider interfaces (`AiProvider`, `SummaryProvider`, `EmbeddingProvider`, etc.) default to local-first execution with optional, explicitly consented cloud opt-in and zero silent fallback.
- **Alternatives Considered:** Cloud-only AI or AI enabled by default.
- **Rationale:** Preserves offline-first privacy and ensures unsupported devices remain 100% functional.
- **Consequences:** Requires model capability detection and strict privacy filtering (`AiPrivacyPolicy`).
- **Risks:** Prompt injection from journal text; mitigated by delimiter isolation and policy enforcement.
- **Dependencies:** `AI_ARCHITECTURE.md`.
- **Owner Approval:** Binding defaults #11, #12 (`OD-010`).
