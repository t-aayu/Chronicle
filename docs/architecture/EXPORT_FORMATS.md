# Chronicle — Export and Long-Term Portability Contract (Phase 5)

## 1. Export vs. Backup Distinction
Exports are **human-readable or structured portability snapshots**, **not** full restorable encrypted backups. Every export UI must clearly warn the user when exporting unencrypted plaintext/media and require fresh authentication to optionally include `isLocked = 1` entries.

## 2. Supported Export Formats
| Format | Features | Key Contracts |
|---|---|---|
| **PDF** (Entry, Chapter, Yearbook, Memoir) | F50–F53 | Paginated layout, embedded Unicode/Hindi fonts, bounded streaming memory, original captions |
| **Markdown / TXT** | F54 | UTF-8 encoding, canonical Markdown preserved, safe filename sanitization (no path traversal) |
| **JSON** | F55 | Versioned JSON schema (`exportSchemaVersion`), stable UUIDs, UTF-8 |
| **CSV** | F55 | Documented column headers; **spreadsheet formula-injection protection** (prefix cells starting with `=`, `+`, `-`, `@`, `\t`, `\r` with `'`) |
| **Standalone HTML** | F56 | Self-contained offline archive with relative local media links, **HTML-escaped user content** (XSS safe), zero external scripts/fonts/tracking |
| **Original Media** | F57 | Decrypts and writes exact original bytes verified against stored `sha256Hex` |

All large exports stream via staging buffers and clean temporary files immediately on completion or cancellation.
