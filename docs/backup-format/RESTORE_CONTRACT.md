# Chronicle — Restoration and Merge Contract

**Default Mode:** Merge Restoration (`F70`)  
**Alternative Mode:** Full Replacement Restoration (`F72`, requires **double confirmation**)  
**Symmetry (`OD-002`):** Enforces 16 GiB / 100,000 files default, or controlled advanced mode up to 128 GiB / 500,000 files with explicit user authorisation.

## 1. Authentication & Validation Before Mutation
- No unverified archive content may be published into the live database or managed media store. Partial authentication is never proof of a valid archive.
- Reject path traversal (`../`), absolute paths, invalid filenames, duplicate archive paths, directory/unsupported entry abuse, nested archive bombs, and integer overflows.
- Compression-ratio thresholds (`100:1` text, `10:1` media) trigger additional scrutiny/validation alongside hard expanded-size and file-count ceilings.

## 2. 16-Step Restoration Workflow & Early Phase 1 Gate
1. Select `.chronicle` backup (SAF URI) -> 2. Decrypt & authenticate -> 3. Validate structure & limits -> 4. Check `formatVersion` -> 5. Verify `checksums.json` SHA-256 -> 6. Storage preflight (`2x` delta + safety backup) -> 7. Stage isolated -> 8. Preview counts/conflicts (`F69`) -> 9. Identify duplicates/conflicts (`F71`) -> 10. Confirm (2x for replace) -> 11. **Create verified pre-restore safety backup (`F73`); abort on failure** -> 12. Freeze writers -> 13. Commit via recovery journal + `@Transaction` + staged media -> 14. Verify references/hashes -> 15. Rebuild FTS/semantic indexes -> 16. Publish report.
- **Early Phase 1 Portable Recovery Gate:** Before Phase 1 is accepted for real-world data, provide a minimal verified `.chronicle` backup/restore path for Phase 1 records (constrained to empty/non-destructive destination until Phase 6C merge UI is built).

## 3. Idempotency, Revisions, Locked Entries & Deleted Records
- **Idempotency:** Same UUID + identical canonical content = skip; divergent content = deterministic conflict copy preserving relationships, revision UUIDs, ancestry, and `isPinned` status (`OD-005`).
- **Deleted Records (`OD-004`):** Preview tombstones; never silently resurrect intentionally deleted local records or silently delete active local records.
- **Locked Entries (`OD-007`):** Restored locked entries remain `isLocked = 1` on the destination device and are protected under the destination installation's local encryption keys.
