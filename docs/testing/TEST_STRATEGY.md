# Chronicle — Testing Strategy

## 1. Test Pyramid & Tooling
- **JVM Unit Tests (`app/src/test/`):** JUnit 4, Kotlin Coroutines Test (`kotlinx-coroutines-test`). Fast, deterministic, using injected `ClockProvider` and in-memory/temp-dir fixtures.
- **Robolectric / Room Migration Tests (Phase 1+):** `MigrationTestHelper` with exported Room JSON schemas for every `n -> n+1` migration.
- **Compose UI & Instrumented Tests (`app/src/androidTest/`):** `compose-ui-test-junit4`, AndroidX Test Runner/Espresso.
- **Macrobenchmark (Phase 4/7):** Cold start and 100k-entry scrolling/search benchmarks on physical reference hardware.

## 2. Honest Status Reporting Rules
Every verification item must be classified strictly as one of:
- `EXECUTED_PASSED`
- `EXECUTED_FAILED`
- `NOT_EXECUTED`
- `BLOCKED_BY_ENVIRONMENT`
- `REQUIRES_PHYSICAL_DEVICE`
- `FUTURE_PHASE_TEST`

If an Android emulator or physical device is unavailable in the build environment, instrumented and device tests **must** be reported as `NOT_EXECUTED` / `REQUIRES_PHYSICAL_DEVICE`—never `PASS`.
