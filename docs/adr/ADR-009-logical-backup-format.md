# ADR-009: Logical Versioned `.chronicle` Backup Format

- **Status:** PROPOSED
- **Context:** Raw SQLite database copies are fragile across Room schema versions and SQLCipher upgrades.
- **Decision:** Use a versioned logical JSON + attachment archive inside `.chronicle` (`manifest.json`, `data/*.json`, `attachments/*`, `integrity/checksums.json`).
- **Alternatives Considered:** Raw SQLite file backup.
- **Rationale:** Enables schema-versioned merge restoration, conflict preview, and long-term forward compatibility.
- **Consequences:** Slightly more serialization work than raw file copy, handled via streaming JSON.
- **Risks:** Large JSON files on 100k+ entries; mitigated by streaming `JsonReader`/`JsonWriter`.
- **Dependencies:** `kotlinx.serialization`, `BACKUP_FORMAT.md`.
- **Owner Approval:** Approved in master specification.
