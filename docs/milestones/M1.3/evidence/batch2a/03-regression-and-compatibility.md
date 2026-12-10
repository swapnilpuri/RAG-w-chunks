# CP-2A-03 / CP-2A-04: regression and compatibility evidence (SEC-004a)

All runs: JDK 21 (`maven:3.9.12-eclipse-temurin-21` locally, Temurin 21.0.13 in CI), no `.env`, provider egress blocked, disposable infrastructure only.

## 1. Test counts against the accepted Batch 1 baseline

| Lane | Module | Batch 1 accepted | Batch 2A | Change |
|---|---|---:|---:|---|
| Hermetic unit and context | database-migrations | 20 | 20 | none |
| | demorag | 59 | 76 | +1 dotenv positive control, +16 compatibility tests |
| | document-streaming-ingestion-service | 48 | 53 | +1 dotenv positive control, +4 compatibility tests |
| | **total** | **127** | **149** | +22 |
| Disposable database integration | database-migrations | 36 | 36 | none |
| | demorag | 18 | 18 | none |
| | document-streaming-ingestion-service | 6 | 6 | none |
| | **total** | **60** | **60** | none |
| **Java total** | | **187** | **209** | |
| Compose smoke checks | | 16 | 16 | none |

Failures 0, errors 0, skipped 0 in every lane. Required evidence checks: unit lane "11 denied lookups, all from deliberate probes"; DB lane "fixture reachable=1, direct-IP blocked=8/8, DNS blocked=2/2".

**Preservation of the accepted suites** (static inventory of `@Test` methods, `e7a1e08` against Batch 2A): 167 → 189, **none removed or renamed**. The 22 added methods are listed in §3. Modified existing test files:

| File | Change | Traceability |
|---|---|---|
| `AbstractDebugEndpointsDisabledTest`, `DebugEndpointsDevProfileTest` | one import: `AutoConfigureMockMvc` moved to `org.springframework.boot.webmvc.test.autoconfigure` | Bodies and assertions unchanged (SEC-002 / AC-M1.4-01 suites) |
| `DotenvIsolationTest` (both services) | same two test methods; resource `.env.properties` → `config/application.properties`; property-source name `env` → `dotenvPropertySource-systemEnvironment`; new third method (positive control) | Same TEST-003 / SEC-006a / AC-M1.4-04 assertions: the sentinel `.env` is never loaded and spring-dotenv provably runs. The positive control adds: Boot 4 integration loads a `.env` when pointed at it, the real environment wins, and nothing is exported to system properties. |

The 91 accepted M1.1-A tests and the 10 DEF-012 DOCX regression tests (`StreamingDocumentProcessorTest` 13, `DocumentProcessorTest` 2) run unchanged and pass.

## 2. Behaviour preservation (CP-2A-03 items)

| # | Behaviour | Evidence |
|---|---|---|
| 1 | Both application contexts start in the isolated configuration | `DemoragApplicationTests`, `DocumentIngestionServiceApplicationTests`, `HermeticContextIsolationTest` (both) |
| 2 | Required configuration binds | `ProviderConfigurationCompatibilityTest` (all production `spring.ai.*` keys), `RetrievalPropertiesTest`, `DatabaseCredentialConfigurationTest`, `DatabaseTargetConfigurationTest` |
| 3 | No provider request during startup | Egress guard: 11 denials, all deliberate probes, also with the real Google GenAI clients built in `ProviderConfigurationCompatibilityTest` |
| 4–5 | Basic and Enhanced Vector RAG | `RetrievalCorrectnessIT`, `RetrievalConsistencyIT`, `DemoragDatabaseIT` (mocked chat model, generated vectors), `RagApiContractTest` |
| 6–7 | v1 API contract, field names and types | `RagApiContractTest`: 10 tests, **also run unchanged on the Boot 3.5.6 baseline** (only the two relocated imports swapped back) and passing there. `JacksonApiSerializationCompatibilityTest`: Jackson 3 output is byte-identical to Jackson 2 for every response shape, and request binding matches (including `"enhanced": true`). |
| 8 | Existing no-evidence and failure behaviour | Unchanged code paths; `RagApiContractTest` pins the 400 and 500 bodies. HD-06 changes are not introduced. |
| 9 | Embedding validation | `QueryEmbeddingValidationTest`, `EmbeddingVectorsTest`, retrieval and ingestion ITs |
| 10 | Database mappings and transactions (Hibernate 7) | `IngestionDatabaseIT` (6), `DemoragDatabaseIT`, `RuntimeRolePrivilegeIT`; `JacksonCompatibilityTest` for stored metadata JSON |
| 11 | Camel routes on synthetic fixtures | `CamelRouteCompatibilityTest`: route ids, resolved consumer options (`preMove`, `readLock=changed`/5000, `noop=false`, `delete=false`, default `.camel` move, include filter), success and handled-failure paths, and the exact on-disk end state. The expected end state was **recorded by running the same test on Camel 4.2.0**. Plus `CamelFilePollingIsolationTest` and its positive control. |
| 12 | Document parsers | `DocumentProcessorTest`, `StreamingDocumentProcessorTest` (DEF-012 DOCX) |
| 13 | Development diagnostics boundary | 9 `DebugEndpoints*` / `DebugControllerActivationTest` classes (dev-only, loopback, excluded by default) |
| 14 | Services never run Flyway | Enforcer `ban-flyway-in-services` passes; no Flyway in either service JAR; `spring.flyway.enabled=false` unchanged |
| 15 | Explicit migration | Compose smoke: explicit migration, full conformance, validate, idempotent second migration (16/16) |
| 16 | ANN retrieval and exact fallback | `RetrievalCorrectnessIT`, `AnnIndexIdentityIT`, `RetrievalConsistencyIT` (underfill fallback, index identity, repeatable read) |

Provider identity: chat `gemini-2.5-flash`, temperature 0.5; embeddings `gemini-embedding-001` with no output-dimension override (3072 default); API-key mode (Gemini Developer API, not Vertex AI); no image model (the Spring AI 2 image module is an optional dependency and absent). The custom Gemini REST embedding client (OkHttp, Jackson 2) is unchanged.

## 3. Tests added in Batch 2A

`demorag`: `RagApiContractTest` (10), `JacksonApiSerializationCompatibilityTest` (2), `ProviderConfigurationCompatibilityTest` (4), `DotenvIsolationTest#positiveControl…` (1).
`document-streaming-ingestion-service`: `CamelRouteCompatibilityTest` (2), `JacksonCompatibilityTest` (2), `DotenvIsolationTest#positiveControl…` (1).

These pin existing behaviour only. They are not DEF-019 (typed DTOs), DEF-011 (file lifecycle) or any other Batch 2B work.

## 4. Generated-vector ANN benchmark (`RetrievalBenchmarkIT`, unchanged definition)

Same corpus as Batch 1 (10,000 × 3072, fingerprint `f347aa2126960639fde5b390c5030d7b`). Descriptive only; one local run on Docker Desktop.

| mode | candidates | ef_search | stage-1 plan | recall@10 mean | min | median ms | p95 ms | Batch 1 recall / median ms |
|---|---:|---:|---|---:|---:|---:|---:|---|
| EXACT (reference) | - | - | full scan | 1.000 | 1.000 | 53.92 | 55.98 | 1.000 / 52.83 |
| ANN + exact rerank | 10 | 10 | HNSW index scan | 0.950 | 0.700 | 3.05 | 4.00 | 0.958 / 2.08 |
| ANN + exact rerank | 20 | 40 | HNSW index scan | 1.000 | 1.000 | 3.06 | 3.87 | 1.000 / 2.66 |
| **ANN + exact rerank (default)** | **40** | **100** | **HNSW index scan** | **1.000** | **1.000** | 3.90 | 4.42 | 1.000 / 3.34 |
| ANN + exact rerank | 200 | 400 | no index (planner scan + sort) | 1.000 | 1.000 | 214.55 | 219.67 | 1.000 / 212.35 |

At the default setting, recall@10 is 1.000 and the plan uses `document_chunks_embedding_halfvec_cosine_idx`. The 0.950 at 10/10 lies within the recorded run-to-run variation (CF-B1-05: 0.932–0.958). The planner choice at LIMIT 200 is unchanged. Latencies are from a different run and machine state and are not claimed to be equivalent. Retrieval code and SQL are unchanged.

## 5. Checkpoint CI (pushes to the feature branch)

| Run | Head | Result |
|---|---|---|
| [48487977516](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48487977516) | `882db9d` (CP-2A-02) | Build job **failed** in the compose smoke test (migrations CLI without Flyway, §4 of [02](02-dependency-before-after.md)); unit 129 and DB lane 60 passed; hygiene and JDK 25 passed |
| [48489714924](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48489714924) | `d2c7bf2` (CLI fix + CP-2A-03) | **success**: hygiene, build (unit 20/76/53, DB 36/18/6, smoke 16/16), JDK 25 rejection |

The final exact-head CI is reported in the PR handoff.
