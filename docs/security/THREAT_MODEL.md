# Chronicle — Security Threat Model

## 1. Assets Protected
- Journal entries, drafts, revision history, structured reflections, lessons, decisions, and future letters.
- Managed attachments (photographs, audio recordings, PDFs/documents, thumbnails).
- Full-text search indexes and semantic vector embeddings.
- Backup archives (`.chronicle`), backup passwords, PIN verifiers, and optional AI API credentials.

## 2. Threat Matrix & Mitigations
| Threat | Mitigation Contract | Residual Risk / Limit |
|---|---|---|
| Unauthorised access to unlocked device | Optional PIN + Biometric lock (`F58`), configurable auto-lock (`F59`), individual entry locks (`F63`: device-key encryption + fresh auth + derived-data access controls, `OD-007`) | If user disables app lock and hands over unlocked phone, OS access is unrestricted |
| Device loss or theft | At-rest encryption (`F60`: SQLCipher DB + AES-256-GCM attachments) with Android Keystore-wrapped keys | Brute-force of weak device screen lock on unpatched hardware |
| Unencrypted DB / shared-storage extraction | Private app storage only, `allowBackup=false`, OS cloud backup disabled, no plaintext media in shared storage | Rooted/compromised OS can dump process memory while unlocked |
| Backup theft | `.chronicle` archives encrypted with user password (PBKDF2-HMAC-SHA256 + AES-256-GCM) | Weak user-chosen backup password |
| Malicious `.chronicle` archives | Authenticated AEAD verification before parsing, zip-slip path traversal rejection, expanded size/count/ratio limits (`OD-002`) | None if limits enforced before staging |
| Plaintext temp files / logs / crash reports | Zero journal content in Logcat; staging files encrypted or memory-bounded and immediately wiped | OS swap/RAM inspection on rooted devices |
| Notification & recents previews | Generic redacted notification text (`F61`); optional `FLAG_SECURE` (`F62`) | Physical shoulder-surfing / camera photography |
| Search, widget, memory, AI, export leakage | Locked entries (`isLocked = 1`) excluded from FTS, semantic search, widgets, memories, analytics, AI, and default exports | User explicitly authorizing export of locked entry |
| Storage corruption during write/restore | Staged writes, SHA-256 verification, mandatory pre-restore safety backup, recovery journal | Catastrophic NAND hardware failure with no external backup |

## 3. Explicit Out-of-Scope Guarantees
Chronicle **cannot** protect against:
- Rooted, bootloader-unlocked, or malware-compromised Android devices while the app is unlocked in memory.
- Physical coercion or shoulder-surfing / external photography of the screen.
- Files previously exported in plaintext (Markdown/PDF/HTML) or opened in third-party apps.
