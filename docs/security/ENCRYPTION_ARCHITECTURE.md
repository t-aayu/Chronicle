# Chronicle — Encryption and Key Management Architecture

## 1. Mandatory Phase 1A Foundational Encryption & SQLCipher Runtime Gate
Phase 1A must store drafts, entries, and metadata encrypted from day one (never plaintext-first). Before Phase 1A is accepted, runtime verification on an Android device/emulator must pass all 14 checks:
1. Encrypted DB creation -> 2. Opening with correct key -> 3. Record insertion -> 4. Record retrieval -> 5. Reopen after app restart -> 6. Wrong-key rejection -> 7. Ordinary SQLite tools cannot read content -> 8. No sensitive plaintext in WAL/journal sidecars -> 9. Room transactions -> 10. Explicit migrations -> 11. Encrypted FTS compatibility -> 12. English & Hindi FTS indexing -> 13. Keystore key wrapping/unwrapping -> 14. Key-invalidation failure handling.
- **Fail-Closed Rule:** If encrypted DB initialization fails, never open an unencrypted DB, never replace an existing key, never delete an existing DB, and never call `fallbackToDestructiveMigration()`.

## 2. Credential Separation & Device-Local Key Hierarchy
App PIN, biometric auth, `DEK_DB`, `DEK_MEDIA`, portable backup password, and Keystore-protected unattended backup credential material are strictly separate.
- `KEK` is a non-exportable AES-256-GCM key in Android Keystore wrapping 256-bit `DEK_DB` and `DEK_MEDIA`.
- Portable `.chronicle` backups never depend on Keystore keys; they use independent password-based `PBKDF2WithHmacSHA256` + streaming `AES-256-GCM`.
