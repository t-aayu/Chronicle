# AGENTS.md — Permanent Instructions for AI Coding Agents

These rules govern every AI coding agent working on **Chronicle — Officer's Journal**.

1. **Authoritative Specification:** Read `Chronicle_Product_Design_and_Technical_Specification.docx` and `docs/requirements/APPROVED_SCOPE.md` before making changes.
2. **Phase Discipline:** Implement **only** the currently authorised phase or subphase (`docs/phases/PHASE_STATUS.md`). Never implement future-phase features opportunistically.
3. **Preserve Working Functionality:** Do not delete working code, tests, or configurations without explicit justification.
4. **No Destructive Database Migrations:** `fallbackToDestructiveMigration()` is strictly prohibited. Always write explicit Room migrations and export schema snapshots.
5. **Never Weaken Encryption:** Do not weaken key derivation, AEAD ciphers, Android Keystore wrapping, or database/attachment encryption without explicit owner approval.
6. **Offline-First & No Mandatory Cloud:** Never introduce mandatory internet connectivity, user accounts, Google Drive APIs, or unapproved cloud sync.
7. **Zero Sensitive Logging:** Never log journal titles, bodies, tags, attachment filenames, passwords, keys, or PINs in Logcat, crash reports, or analytics.
8. **Zero Telemetry:** Never add external analytics, crash-reporting SDKs, ads, or usage tracking.
9. **Feature Traceability:** Maintain `docs/requirements/FEATURE_MATRIX.md` with exact feature IDs (`F01`–`F82`). Do not mark a feature `IMPLEMENTED` or `DEVICE_VERIFIED` unless its acceptance criteria and tests are actually complete and verified.
10. **Honest Reporting:** Report exact commands executed, actual pass/fail results, and `NOT_RUN` for any check requiring an emulator or physical device not available in the environment. Never fabricate test results.
11. **Automated Tests:** Every behavioral change must include deterministic unit/integration tests using injected clocks and fixtures.
12. **Scope Changes:** Any proposed addition or change to the 82 approved features or 18 binding defaults must be logged in `docs/requirements/OWNER_DECISIONS.md` and approved by the owner before implementation.
