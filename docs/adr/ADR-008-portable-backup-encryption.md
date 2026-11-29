# ADR-008: Portable Backup Encryption

- **Status:** ACCEPTED (Phase 0 spike verified; production streaming AEAD scheduled for Phase 1 early gate / Phase 6B)
- **Context:** Backups must be restorable on a brand-new device without the original device's Android Keystore.
- **Decision:** Encrypt `.chronicle` archives with a user-chosen password using `PBKDF2WithHmacSHA256` (210,000 iterations, 32-byte salt) + `AES-256-GCM` with authenticated header AAD.
- **Alternatives Considered:** Device-Keystore-wrapped backups (breaks cross-device recovery) or unauthenticated ZIP password (ZipCrypto is broken).
- **Rationale:** Standard Java/Android `JCA` primitives with zero custom cryptography and full header/payload authentication.
- **Consequences:** Password cannot be recovered if forgotten.
- **Risks:** Weak user passwords; mitigated by password-strength guidance in UI.
- **Dependencies:** `javax.crypto`, `BACKUP_FORMAT.md`.
- **Owner Approval:** Binding default #6.
