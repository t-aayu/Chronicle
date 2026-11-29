# ADR-007: Managed Encrypted Attachment Storage

- **Status:** ACCEPTED
- **Context:** External `content://` URIs can be revoked or deleted by other apps.
- **Decision:** Copy imported photos, documents, and recorded audio into app-private encrypted storage (`filesDir/media/blobs/<uuid>.enc`) using streaming AES-256-GCM and SHA-256 verification.
- **Alternatives Considered:** Referencing external gallery URIs directly.
- **Rationale:** Guarantees attachment longevity, integrity verification, and at-rest confidentiality.
- **Consequences:** Doubles storage for copied media if user keeps original in gallery; requires orphan reconciliation.
- **Risks:** Partial writes on crash; mitigated by staged writes and Room `@Transaction` publication.
- **Dependencies:** `ResourceLimits`, `FileProvider`.
- **Owner Approval:** Binding default #5.
