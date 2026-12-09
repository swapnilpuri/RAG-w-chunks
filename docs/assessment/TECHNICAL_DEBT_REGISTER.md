# Technical Debt Register

> **Status:** M0 deliverable — PROPOSED, pending human review. Debt items are things that work (or mostly work) but raise the cost of change. Defects are tracked in [FINDINGS_REGISTER.md](FINDINGS_REGISTER.md); each debt item links to its finding.

| ID | Debt | Where | Interest (cost of leaving it) | Finding | Paydown milestone |
|---|---|---|---|---|---|
| TD-01 | Schema created by `init.sql` at container first start; no migrations | ingestion `init.sql`, compose | Every schema change (index strategy, KB model, versioning) needs manual DB resets | ARCH-001 | M1.1 |
| TD-02 | Unpinned, deprecated `ankane/pgvector:latest` (pgvector 0.5.1, 2023) | compose | Non-reproducible environments; missing halfvec/quantization features | ARCH-001 | M1.1 |
| TD-03 | Embedding dimension defined in six places | entity, init.sql, both properties, synthetic-data | Silent mismatches (already happened: 768 vs 3072) | DEF-004 | M1.1 |
| TD-04 | Two embedding clients (OkHttp in ingestion, Spring AI / custom in demorag) | both modules | Different retry, auth and normalization behaviour per side | ARCH-003 | M2 |
| TD-05 | Two chunkers and two ingestion services, one unused | ingestion `ChunkingService`, `IngestionService`, `DocumentProcessor` | Tests cover the unused path; confusion about which is live | ARCH-002, TEST-002 | M1.2 / M1.4 |
| TD-06 | Dead files (`RagController.javaold`), stray `poi-ooxml-schemas` 4.1.2 | demorag, ingestion POM | Classpath conflicts, noise | ARCH-002 | M1.4 |
| TD-07 | Untyped `Map<String,Object>` API responses; `enhanced` flag as string | `RagController` | No contract, no OpenAPI, hard for UI and evaluation to consume | DEF-019 | M1.3 |
| TD-08 | Hard-coded strategy selection (two services, if/else) | controller, services | Every new strategy requires controller edits | DEF-019 | M3.1 (strategy registry) |
| TD-09 | Configuration keys that are ignored or undefined | properties | False sense of control (e.g. batch size) | DEF-021, PERF-001 | M1.3 / M7 |
| TD-10 | Context-load tests depend on environment and start the file poller | tests | Flaky CI, side effects on local folders | TEST-003 | M1.1 (moved from M1.4, HD-15) |
| TD-11 | CI only for one module and one branch | `.github/workflows/maven.yml` | Regressions in ingestion and UI undetected | TEST-004 | M1.4 |
| TD-12 | Logging at DEBUG with content | properties | Noise, privacy | SEC-003 | M1.4 |
| TD-13 | Filename as document identity | schema, ingestion | Blocks versioning, multi-folder, re-ingestion | DEF-010 | M1.2 (hash) → M6.1 (versions) |
| TD-14 | Single global corpus | schema | Blocks KBs, access control, A/B indexes | ARCH-005 | M3.2 / M6.1 |
| TD-15 | Evaluation assets with no runner; schema differs from docs | synthetic-data | Quality cannot be measured | TEST-005 | M3.1 / M4.1 |
| TD-16 | Stale diagrams; no standards file | puml, repo root | Onboarding and agent work rely on outdated pictures | DOC-002, DOC-003 | M2 |
| TD-17 | "Streaming" readers materialise DOCX/XLSX; PDFBox loads whole PDF | `StreamingDocumentProcessor` | Memory limits on large files — the project's headline use case | PERF-003 | M6.3 |
| TD-18 | Blocking synchronous LLM calls without timeouts | demorag services | Thread exhaustion under provider latency | PERF-004 | M1.3 |
| TD-19 | Sequential per-chunk embedding calls | ingestion `EmbeddingService` | Ingestion time and rate-limit exposure scale linearly | PERF-001 | M7 |
