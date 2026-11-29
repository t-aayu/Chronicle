# Chronicle — Location and Permissions Contract

## 1. Principle of Minimal & Contextual Permissions
- **Phase 0:** Zero runtime permissions declared or requested for unimplemented features.
- **Contextual Requests:** Permissions are requested only when the user initiates the corresponding action; denial never blocks unrelated journaling.
- **No Broad Storage Access:** Use Android Photo Picker (`ACTION_PICK_IMAGES` on API 33+, `GetContent` fallback on API 29–32) and Storage Access Framework (`OPEN_DOCUMENT`, `OPEN_DOCUMENT_TREE`). Never request `MANAGE_EXTERNAL_STORAGE` or `READ_EXTERNAL_STORAGE` where scoped APIs suffice.

## 2. Permission Matrix (Future Phases)
| Permission | Phase | Purpose | Denial Behaviour |
|---|---|---|---|
| `RECORD_AUDIO` | Phase 2B | Voice journal recording | Text/photo journaling unaffected; clear rationale |
| `POST_NOTIFICATIONS` (API 33+) | Phase 3C / 5C | Decision/letter/journal reminders | In-app due indicators still work; reminder toggle explains denial |
| `ACCESS_COARSE_LOCATION` / `ACCESS_FINE_LOCATION` | Phase 2C | Opt-in foreground location tag | Manual location entry remains available |
| SAF Persisted Tree URI | Phase 6B | Automatic local `.chronicle` backups | Manual backup via `CREATE_DOCUMENT` remains available |

## 3. Location Rules (F40)
- **Opt-In & Foreground Only:** Automatic location tagging is disabled by default; captured only while actively creating a new current-time entry.
- **No Background Location:** `ACCESS_BACKGROUND_LOCATION` is **strictly prohibited**.
- **Backdating Rule:** Backdated entries (`occurredDate != today`) must **never** automatically receive the current device location.
- **User Control:** Supports approximate precision, manual editing, and one-tap removal. Online reverse geocoding (if ever offered) requires separate explicit consent.
