# ADR-012: Storage Access Framework (SAF) for External Files

- **Status:** ACCEPTED
- **Context:** Android 10+ (API 29+) enforces Scoped Storage.
- **Decision:** Use Android Photo Picker (`ACTION_PICK_IMAGES` with `GetContent` fallback) for media import, `ACTION_OPEN_DOCUMENT_TREE` with persisted URI grants for automatic backup folders, and `ACTION_CREATE_DOCUMENT` for manual exports/backups.
- **Alternatives Considered:** Requesting `MANAGE_EXTERNAL_STORAGE`.
- **Rationale:** Complies with Android Scoped Storage, least-privilege security, and Play Store policies.
- **Consequences:** Must handle revoked SAF URI grants gracefully.
- **Risks:** OEM SAF picker quirks; requires physical-device testing.
- **Dependencies:** `PERMISSIONS.md`.
- **Owner Approval:** Approved in master specification.
