# Chronicle — Navigation Architecture Contract

**Selected Framework:** **AndroidX Navigation 3** (`androidx.navigation3:navigation3-runtime`, `androidx.navigation3:navigation3-ui`, `androidx.lifecycle:lifecycle-viewmodel-navigation3` `1.0.1`, documented in `ADR-019`).

## 1. Framework Evaluation
- **API 29 Compatibility:** Verified at compile/lint level (`minSdk = 29`).
- **State & Back Stack:** Uses `rememberNavBackStack` with `@Serializable NavKey` routes, surviving configuration changes and process death via Kotlin serialization.
- **Testability & Future Integration:** Pure Kotlin `NavKey` objects are unit-testable and cleanly support future Android Share Sheet intents, home screen widgets, and deep links without embedding sensitive journal text.

## 2. Five Primary Destinations & Security Rules
1. `TodayRoute` (Today), 2. `TimelineRoute` (Timeline), 3. `CreateRoute` (Create), 4. `ChaptersRoute` (Chapters), 5. `LibraryRoute` (Library).
- Global/future routes (`SearchRoute`, `SettingsRoute`, `EntryReaderRoute(entryId)`, etc.) pass **only stable UUIDs**—never titles, body excerpts, or private text.
