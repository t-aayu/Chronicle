# ADR-019: AndroidX Navigation 3 Framework

- **Status:** ACCEPTED
- **Context:** The Phase 0 Android CLI template initialized `androidx.navigation3` (`1.0.1`) instead of legacy Navigation Compose (`2.x`).
- **Decision:** Retain **AndroidX Navigation 3** (`navigation3-runtime`, `navigation3-ui`, `lifecycle-viewmodel-navigation3` `1.0.1`) with `@Serializable NavKey` routes.
- **Alternatives Considered:** Downgrading/replacing with Navigation Compose `2.x`.
- **Rationale:** Navigation 3 is Compose-native, supports `minSdk = 29`, provides type-safe `@Serializable` back-stack persistence across configuration changes/process death, and cleanly separates route keys from UI for deep links, Share Sheet, and widgets.
- **Consequences:** All feature navigation in Phases 1–7 uses `NavKey` objects carrying only stable UUIDs.
- **Risks:** Newer API surface; mitigated by isolating route definitions in `navigation/`.
- **Dependencies:** `androidx.navigation3`, `kotlinx-serialization`.
