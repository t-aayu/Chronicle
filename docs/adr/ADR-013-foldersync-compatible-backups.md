# ADR-013: FolderSync-Compatible Local Backups

- **Status:** ACCEPTED
- **Context:** Users want off-device backup without Chronicle integrating Google Drive APIs or OAuth.
- **Decision:** Write `.chronicle` archives to a user-selected SAF folder (default label `Chronicle/Backup`) that external apps like FolderSync or Syncthing can sync independently.
- **Alternatives Considered:** Integrating Google Drive REST API directly.
- **Rationale:** Zero cloud SDKs, zero OAuth tokens in app, user retains full choice of sync tool.
- **Consequences:** Chronicle does not control when FolderSync runs; sync status is external.
- **Risks:** Partial file sync if FolderSync reads while writing; mitigated by writing to a temp name or staging and atomic rename on completion.
- **Dependencies:** `BACKUP_POLICY.md`.
- **Owner Approval:** Binding defaults #9, #10.
