# Chronicle — Portable `.chronicle` Backup Format Contract

**File Extension:** `.chronicle`  
**Format Version:** `1` (`minimumReaderVersion = 1`)  
**Archive Limits (`OD-002`):** 16 GiB / 100,000 files default; controlled advanced mode up to 128 GiB / 500,000 files.

## 1. Cryptographic Container Contract
- **Phase 0 Spike vs. Production:** The Phase 0 spike (`ChronicleArchiveSpike`) validates PBKDF2-HMAC-SHA256 + AES-256-GCM + authenticated header AAD in memory. Production Phase 6B (and basic Phase 1 portable recovery) must use **bounded-memory streaming AEAD** supporting multi-gigabyte archives, authenticating chunk identity, ordering, and archive completion (truncated/reordered streams must fail authentication).
- **Key Derivation:** `PBKDF2WithHmacSHA256` with versioned iteration count (`210_000` baseline, calibrated per device), 32-byte `SecureRandom` salt, 256-bit derived key, UTF-8 password encoding.
- **Device Independence:** Recovery depends **only** on the portable backup password—never on device IDs, Android Keystore keys, PINs, or biometric enrolment.

## 2. Decrypted Logical Archive Structure
`manifest.json`, `data/*.json` (including entries, drafts, revisions with `isPinned` & ancestry, chapters, collections, spaces, tags, categories, templates, lessons, decisions, letters, relationships), `attachments/{photographs,audio,documents}/` (per-attachment limits: 50/100/250 MiB, `OD-001`), `settings/preferences.json`, `integrity/checksums.json` (SHA-256).

## 3. Explicit Exclusions
Never included: Keystore keys, wrapped DEKs, PIN verifiers/salts, AI API keys, temporary caches, downloaded AI/transcription models (`OD-010`), or regenerable FTS/embedding indexes.
