# Chronicle — Authentication and Privacy Contracts

## 1. App-Level Authentication & Forgotten PIN Recovery Hierarchy (`OD-006`)
- **PIN:** Salted `PBKDF2WithHmacSHA256` verification with exponential rate limiting persisted across restarts.
- **Recovery Hierarchy:**
  1. **Existing application PIN.**
  2. **Previously authorised strong biometric recovery:** Must be explicitly enabled before the PIN is forgotten, use `BIOMETRIC_STRONG`, be bound to an Android Keystore-backed recovery mechanism (never a bare UI callback), require fresh authentication, and handle `KeyPermanentlyInvalidatedException` safely without data loss.
  3. **Portable encrypted backup recovery:** Uses the independent `.chronicle` backup password. Does not unlock the existing local DB; restores into a clean/reinstalled installation.
  4. **Explicit destructive reset (last resort):** Requires explicit warnings and deliberate confirmation; never executes automatically after failed PIN attempts and never deletes external `.chronicle` backups.
- **Prohibited:** Hardcoded master passwords, developer overrides, hidden recovery codes, server-side resets, security questions, unauthenticated PIN replacement, or plaintext recovery secrets.

## 2. Background Backup & UI Lock Interaction
- Explicitly authorised scheduled backups may execute while the Chronicle UI is locked if Keystore-protected unattended backup credential material is available.
- Background backup execution is strictly purpose-limited: it never unlocks the UI, never exposes plaintext, and is never inherited by AI or ordinary exports. If Keystore/device state prevents access, defer and report.

## 3. Individually Locked Entries (`OD-007`)
- **Protection Model:** Device-key encryption at rest + fresh authentication gate + strict derived-data access controls across all repositories and feature entry points (UI-only filtering is insufficient; not advertised as independent per-entry cryptographic isolation).
- **Zero Derived Leakage:** Locked entries (and their revisions, attachments, thumbnails, extracted lessons, FTS entries, semantic embeddings, AI summaries, and cached previews) are excluded from Timeline previews, Chapter previews, Search, Widgets, Notifications, Memories, Analytics, Yearbooks, Memoirs, AI, and default exports.
- **Backups:** `.chronicle` archives preserve locked entries and `isLocked` flags without disclosing contents during preview; restored locked entries remain locked on the destination device.
