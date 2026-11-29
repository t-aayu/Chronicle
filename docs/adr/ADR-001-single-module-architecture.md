# ADR-001: Single-Module Application Architecture

- **Status:** ACCEPTED
- **Context:** Chronicle is a single-user offline Android application built over Phases 0–7.
- **Decision:** Maintain a single `:app` Gradle module with strict package boundaries (`core/*`, `domain/*`, `data/*`, `feature/*`, `navigation/*`, `worker/*`).
- **Alternatives Considered:** Multi-module per feature/layer from day one.
- **Rationale:** Avoids premature build-graph complexity and boilerplate while preserving clean dependency direction (`Presentation -> Domain -> Data/Core`).
- **Consequences:** Faster iteration in Phases 1–4; packages can be extracted into Gradle modules later if build times warrant it.
- **Risks:** Accidental cross-package coupling; mitigated by code review and package conventions.
- **Dependencies:** Gradle Kotlin DSL, Version Catalog.
- **Owner Approval:** Binding default #3.
