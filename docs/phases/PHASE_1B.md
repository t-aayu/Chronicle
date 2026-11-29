# Chronicle — Phase 1B: Entry Lifecycle and Organisation

**Target Release:** `v0.1.3-phase1b`  
**Status:** `PHASE_1B_COMPLETE` (35/35 JVM Unit Tests + 5/5 Physical-Device Instrumented Tests Passed on `CPH2745 - 17`)

## Verified Runtime Gates (`CPH2745 - 17`)
- Encrypted SQLCipher `MIGRATION_1_2` verified preserving Phase 1A entries/drafts and creating migrated baseline revisions.
- End-to-end Phase 1B lifecycle verified on SQLCipher (`F06`, `F08`, `F09`, `F10`).
- `JournalEntryDao.upsert` uses `@Upsert` (`INSERT` / `UPDATE`) so editing or changing lifecycle flags never triggers `ON DELETE CASCADE` on `entry_revisions` or `entry_tag_cross_ref`.
