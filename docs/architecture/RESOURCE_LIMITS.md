# Chronicle — Resource Limits and Storage Management

All resource limits are centralised in `com.chronicle.journal.core.common.ResourceLimits` and `RetentionPolicies.kt` using binary IEC units (**KiB = 1,024**, **MiB = 1,048,576**, **GiB = 1,073,741,824**) and checked 64-bit arithmetic (`Math.addExact` / `Math.multiplyExact`).

## 1. Approved & Technical Limits (`OD-001`, `OD-002`, `OD-003`, `OD-004`, `OD-005`, `OD-010`)

| Limit | Approved Value | Status | Notes |
|---|---|---|---|
| Photograph max size | **50 MiB** | `OD-001` Approved | Per-attachment limit (not combined per-entry limit) |
| Document max size | **100 MiB** | `OD-001` Approved | Per-attachment limit |
| Audio recording max size | **250 MiB** | `OD-001` Approved | Per-attachment limit |
| Journal entry body max | **2 MiB** | Internal | Prevents SQLite `CursorWindow` overflow |
| Attachments per entry | **50** | Internal | Aggregate storage governed by disk preflight |
| Archive default max expanded size | **16 GiB** | `OD-002` Approved | Default backup & restore ceiling |
| Archive default max file count | **100,000** | `OD-002` Approved | Default backup & restore file-count ceiling |
| Archive advanced max expanded size | **128 GiB** | `OD-002` Approved | Controlled advanced mode; requires explicit user authorisation |
| Archive advanced max file count | **500,000** | `OD-002` Approved | Controlled advanced mode; requires explicit user authorisation |
| Compression warning thresholds | **100:1** (text), **10:1** (media) | `OD-002` Approved | Scrutiny warning triggers, not unconditional proof of malice |
| Scheduled backup retention | **3 daily, 2 weekly, 1 monthly** | `OD-003` Approved | Configurable; overlap allowed; manual/safety backups protected |
| Trash retention | **30 days** | `OD-004` Approved | Configurable; measured from trash timestamp; archived exempt |
| Revision retention | **100 revisions / entry** | `OD-005` Approved | Preserves original published, latest 20, pinned, & referenced revisions |
| Local AI + transcription models | **4 GiB soft cap** | `OD-010` Approved | Warn + explicit authorisation to exceed; excluded from backups |
| Streaming I/O buffer | **64 KiB** | Internal | Bounded memory during media/backup streaming |
| Concurrent file jobs | **2** | Internal | Prevents I/O thrashing |
| Thumbnail max dimension | **512 px** | Internal | Bounded gallery memory & disk footprint |
| Temporary staging lifetime | **24 hours** | Internal | Cleanup of interrupted imports/exports |

## 2. Backup/Restore Symmetry & >128 GiB Future Strategy
- Chronicle must never create a `.chronicle` backup that violates its own restoration limits.
- If a journal exceeds **16 GiB / 100,000 files**, Chronicle offers controlled advanced mode (up to **128 GiB / 500,000 files**) after storage preflight and explicit user confirmation—never silently truncating or excluding attachments.
- Journals exceeding the absolute **128 GiB / 500,000 file** ceiling are refused safely with existing data preserved; future support beyond 128 GiB would require a separately approved multipart/segmented archive format in a post-v1.0 specification.
