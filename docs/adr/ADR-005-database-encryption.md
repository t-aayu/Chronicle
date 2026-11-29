# ADR-005: Database Encryption with SQLCipher for Room

- **Status:** ACCEPTED (Compilation & packaging verified in Phase 0; runtime verification gated on Phase 1A)
- **Context:** Journal text, revisions, and FTS indexes must be encrypted at rest on API 29+.
- **Decision:** Use `net.zetetic:sqlcipher-android` as the `SupportOpenHelperFactory` for Room, supporting transactions, migrations, and FTS.
- **Alternatives Considered:** Unencrypted Room with app-level column encryption (breaks FTS and indexing), or deprecated `androidx.security:security-crypto`.
- **Rationale:** SQLCipher provides genuine full-file AES-256 encryption at rest while preserving Room SQL, migrations, and FTS.
- **Consequences:** Adds native `.so` libraries (~2–4 MiB per ABI); requires Keystore-wrapped DB passphrase.
- **Risks:** Native library ABI compatibility; must test on physical ARM64/x86_64 devices.
- **Dependencies:** Room, SQLCipher for Android, Android Keystore.
- **Owner Approval:** Binding default #5 (specific library choice validated in Phase 0).
