# ADR-004: Markdown as Canonical Journal Representation

- **Status:** ACCEPTED
- **Context:** Journal entries must remain readable and editable decades from now independent of any editor library.
- **Decision:** Store all journal bodies as UTF-8 CommonMark Markdown, using `org.commonmark:commonmark` for deterministic parsing and lossless mode switching.
- **Alternatives Considered:** Storing HTML or proprietary rich-text JSON spans.
- **Rationale:** Plain Markdown is human-readable, diffable, compact, and tool-independent.
- **Consequences:** Unsupported Markdown syntax is preserved verbatim in Rich Text mode rather than dropped.
- **Risks:** Complex tables/HTML need raw-block fallback in Rich Text mode.
- **Dependencies:** `org.commonmark:commonmark`.
- **Owner Approval:** Binding default #4.
