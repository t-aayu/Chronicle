# ADR-006: Android Keystore Key-Wrapping Strategy

- **Status:** ACCEPTED (`OD-006`, `OD-007` approved)
- **Context:** Database and attachment encryption keys must be protected without hardcoding secrets.
- **Decision:** Generate 256-bit random DEKs (`DEK_DB`, `DEK_MEDIA`), wrap them using a non-exportable AES-256-GCM key in Android Keystore, and store wrapped blobs in DataStore.
- **Alternatives Considered:** Storing raw keys in `SharedPreferences` (insecure) or using `EncryptedSharedPreferences` (deprecated in Jetpack Security).
- **Rationale:** Standard, non-deprecated Keystore wrapping works reliably on API 29+.
- **Consequences:** Keystore keys are device-bound; cross-device recovery relies on portable `.chronicle` backups.
- **Risks:** `KeyPermanentlyInvalidatedException` on biometric changes; handled gracefully without wiping data.
- **Dependencies:** `javax.crypto`, Android Keystore, Jetpack DataStore.
- **Owner Approval:** Required for PIN/biometric recovery policy (`OD-006`).
