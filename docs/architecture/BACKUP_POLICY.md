# Chronicle — Backup Destination, Credentials, and Scheduling Policy

## 1. FolderSync-Compatible Local Backup Architecture
- **No Cloud APIs:** Zero direct Google Drive API, OAuth, or cloud accounts.
- **Destination Selection:** Uses Android Storage Access Framework (`ACTION_OPEN_DOCUMENT_TREE` with persisted URI grants) for automatic backups; manual backups allow independent destination selection without altering the automatic destination.
- **User-Visible Default Folder:** `Chronicle/Backup` (displayed via actual SAF display name/relative path where reliably available; never fabricated as an absolute filesystem path).
- **Atomic Publication & SAF Limitations:** Write to a temporary/staged filename and rename on completion where the SAF `DocumentFile` provider supports it; document that some OEM SAF providers do not guarantee atomic rename.

## 2. WorkManager Scheduling & Unchanged-Data Optimisation
- **Best-Effort Scheduling:** WorkManager tracks `lastSuccessfulBackupUtc`, `lastAttemptedBackupUtc`, `nextEligibleRunUtc`, `lastErrorCode`, and `configuredDestinationLabel`.
- **Unchanged-Data Optimisation:** Automatic backups skip creating a duplicate full archive if no backup-relevant data has changed since the last verified backup. Change detection must track entries, drafts, revisions, chapters, tags, categories, attachments, lessons, decisions/reviews, future letters, relevant settings, and deletions/archivals—never entry `updatedAtUtc` alone.

## 3. Unattended Backup Credential Management & App-Lock Interaction
- **Credential Separation:** App PIN, biometric auth, local DB/media keys, portable backup password, and Keystore-protected unattended backup credential material are strictly separate.
- **Unattended Execution While UI Locked:** Explicitly authorised scheduled backups may run while the Chronicle UI is locked if the Keystore-protected backup credential is available, without unlocking the UI, exposing plaintext, or granting access to AI/ordinary exports. If Keystore/device state blocks access, defer and report (`BackupResult.Deferred`)—never bypass encryption or create unencrypted backups.
- **Prohibited Storage:** Never store raw backup passwords in `SharedPreferences`, unencrypted DataStore, Room plaintext, logs, WorkManager `Data`, notifications, or manifests.

## 4. Retention Policy (`OD-003`)
- **Approved Default:** **3 daily, 2 weekly, 1 monthly** verified scheduled backups (independent configurable categories; overlap allowed so a single archive may satisfy multiple slots, retaining up to 6 distinct archives).
- **Protected Backups:** `MANUAL` and `PRE_RESTORE_SAFETY` backups are **never** deleted by scheduled pruning.
- **Pruning Safeguards:** Prune only recognised app-owned `SCHEDULED` archives, only after a replacement is verified, always keeping at least one valid recovery point. Storage-budget warnings never auto-delete protected backups.
