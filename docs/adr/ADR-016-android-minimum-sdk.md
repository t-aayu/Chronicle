# ADR-016: Android 10 (API 29) Provisional Minimum SDK

- **Status:** ACCEPTED (`OD-011` approved)
- **Context:** Chronicle targets broad device compatibility from Android 10 upward.
- **Decision:** Set `minSdk = 29` (Android 10), `compileSdk = 36`, `targetSdk = 36` (matching AGP 9.0.1 tested toolchain). Capability-gate API 31+ Dynamic Color, API 33+ Photo Picker/Notifications/SpeechRecognizer.
- **Alternatives Considered:** Raising `minSdk` to 31 or 33.
- **Rationale:** Supports Scoped Storage, Keystore StrongBox/TEE, and SQLCipher natively without excluding Android 10–11 devices.
- **Consequences:** Must maintain fallback paths for Photo Picker (`GetContent`) and notifications permission check.
- **Risks:** None identified in Phase 0.
- **Dependencies:** `OWNER_DECISIONS.md` (`OD-011`).
- **Owner Approval:** Binding default #15 (`OD-011`).
