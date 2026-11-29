# Chronicle — Performance Architecture & Benchmark Contract

## 1. Engineering Targets (Provisional — Not Yet Measured)
Targets apply to a mid-range Android reference device (e.g., Snapdragon 7-series / Tensor-class, 6–8 GiB RAM, UFS storage) with a **100,000-entry synthetic dataset**:
- **Cold launch:** ≤ 1.5 s
- **Ordinary text entry open:** ≤ 200 ms
- **Indexed FTS keyword search:** ≤ 300 ms
- **Local semantic search (post-model init):** ≤ 2.0 s
- **Draft autosave debounce:** 500–1,000 ms
- **Main thread:** Zero disk I/O, zero network I/O, bounded 64 KiB streaming buffers for media/backup.

## 2. Benchmark Methodology
- **Synthetic Dataset Generator (Test-Only):** Generates 100,000 entries across 20+ overlapping chapters, 1,000+ tags, multi-revision histories, and representative attachment metadata. **Never** bundled or seeded in production builds.
- **Measurements:** AndroidX Macrobenchmark (`StartupTimingMetric`, `FrameTimingMetric`) for cold start & scrolling; JUnit/Benchmark micro-metrics (p50 / p95 / p99) for FTS query latency and streaming memory high-water mark (`Debug.getNativeHeapAllocatedSize`).
- **Reporting Rule:** Targets are reported as achieved **only** when measured on physical hardware and recorded in `docs/testing/`.
