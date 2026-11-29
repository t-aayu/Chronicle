# ADR-017: Material 3 Book-Inspired Visual Design System

- **Status:** ACCEPTED
- **Context:** Chronicle should feel like a calm, personal book/journal rather than a productivity dashboard.
- **Decision:** Implement centralised Material 3 design tokens using the approved palette (`#263E35`, `#B59A70`, `#F4F0E7`, `#141C18`, `#819E8B`, `#D2C4AF`), serif headings, legible sans-serif body, light/dark themes, and optional dynamic colour.
- **Alternatives Considered:** Generic Material baseline blue or custom non-Material UI kit.
- **Rationale:** Delivers a distinctive editorial aesthetic while preserving Material 3 accessibility, TalkBack, font scaling, and dynamic colour support.
- **Consequences:** All feature screens consume `ChronicleTheme` tokens; no hardcoded hex colours in feature code.
- **Risks:** Contrast issues if custom surface combinations are not audited; mitigated by explicit `on*` colour pairings.
- **Dependencies:** Jetpack Compose Material 3.
- **Owner Approval:** Approved in master specification.
