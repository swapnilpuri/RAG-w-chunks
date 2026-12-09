# Findings Register

> **Status:** M0 deliverable — M0/M0.1 conditionally accepted 2026-12-09; reconciled with the approved decisions (HD-01, HD-02, HD-04, HD-07, HD-15, ND-1..ND-3) in M0 baseline step 1 (see [M0_RECONCILIATION_REPORT.md §13](../milestones/M0/M0_RECONCILIATION_REPORT.md#13-post-acceptance-reconciliation-baseline-step-1)). Generated from the JSON/CSV source registers; edit those and regenerate rather than editing tables by hand.
> **Baseline:** branch `cleanup/blog-prep` @ `cc3a174` + uncommitted working tree (see BUILD_AND_TEST_BASELINE.md).

Severity: **Critical** (blocks build/initialization or causes data loss), **High** (incorrect results, security exposure or major risk), **Medium** (degraded quality/operability), **Low** (hygiene).
Verification: `VERIFIED_RUNTIME` (reproduced in M0), `VERIFIED_STATIC` (source inspection), `PLAUSIBLE`, `BLOCKED`.

**Totals:** 49 findings — Critical 2, High 15, Medium 24, Low 8. By type: ARCH 5, DEF 22, DOC 3, PERF 4, SEC 10, TEST 5. By verification: VERIFIED_RUNTIME 29, VERIFIED_STATIC 20.

Machine-readable: [findings.json](findings.json), [findings.csv](findings.csv).

## Summary

| ID | Severity | Title | Component | Verification | Milestone |
|---|---|---|---|---|---|
| [DEF-001](#def-001) | Critical | Uncommitted working-tree edits add a UTF-8 BOM to two Java sources; ingestion module no longer compiles | document-streaming-ingestion-service | VERIFIED_RUNTIME | M1.1 |
| [DEF-002](#def-002) | Critical | Schema init fails: HNSW index on vector(3072) exceeds pgvector's 2000-dimension index limit | document-streaming-ingestion-service/init.sql, docker-compose.yaml | VERIFIED_RUNTIME | M1.1 |
| [ARCH-001](#arch-001) | High | Deprecated, unpinned database image and no schema migration tooling | document-streaming-ingestion-service/docker-compose.yaml, init.sql | VERIFIED_RUNTIME | M1.1 |
| [DEF-003](#def-003) | High | Java toolchain not enforced; build fails on JDK 27 despite README 'Java 21 or higher' | root pom.xml, Readme.md | VERIFIED_RUNTIME | M1.1 |
| [DEF-004](#def-004) | High | Embedding dimension is defined in six places; committed entity declares vector(768) vs schema vector(3072) | document-streaming-ingestion-service, demorag, synthetic-data | VERIFIED_STATIC | M1.1 |
| [DEF-005](#def-005) | High | Streaming chunker drops the configured overlap whenever one read buffer yields several chunks | document-streaming-ingestion-service/src/main/java/com/learning/rag/service/StreamingChunkingService.java | VERIFIED_RUNTIME | M1.2 |
| [DEF-008](#def-008) | High | @Transactional self-invocation: per-chunk REQUIRES_NEW never applies; whole document runs in one long transaction | document-streaming-ingestion-service/src/main/java/com/learning/rag/service/StreamingIngestionService.java | VERIFIED_RUNTIME | M1.2 |
| [DEF-009](#def-009) | High | Empty or whitespace-only documents are recorded as successful ingestions with zero chunks and archived | document-streaming-ingestion-service/src/main/java/com/learning/rag/service/StreamingIngestionService.java, route | VERIFIED_RUNTIME | M1.2 |
| [DEF-010](#def-010) | High | Filename is the document identity: no content hash, no update/version path, collisions across folders | document-streaming-ingestion-service/init.sql, StreamingIngestionService | VERIFIED_RUNTIME | M1.2 |
| [DEF-013](#def-013) | High | Technical failures are reported as 'no relevant information' (error masking) | demorag/src/main/java/com/rag/learning/demorag/service/RagService.java, EnhancedRagService.java | VERIFIED_RUNTIME | M1.3 |
| [DEF-014](#def-014) | High | No-evidence and error paths make an extra paid LLM call and embed the raw user query into an instruction prompt | demorag/src/main/java/com/rag/learning/demorag/service/RagService.java, EnhancedRagService.java | VERIFIED_RUNTIME | M1.3 |
| [DEF-015](#def-015) | High | Enhanced RAG context assembly lets adjacent chunks displace higher-ranked evidence | demorag/src/main/java/com/rag/learning/demorag/service/EnhancedRagService.java | VERIFIED_RUNTIME | M1.3 |
| [SEC-001](#sec-001) | High | No authentication, authorization or rate limiting on any endpoint (cost-abuse exposure) | demorag | VERIFIED_RUNTIME | M1.4 |
| [SEC-002](#sec-002) | High | Unauthenticated debug endpoints expose internals, document content and a write path | demorag/src/main/java/com/rag/learning/demorag/controller/DebugController.java | VERIFIED_RUNTIME | M1.1 |
| [SEC-004](#sec-004) | High | Known-vulnerable dependencies (Java and npm); milestone Spring AI in use | all modules | VERIFIED_RUNTIME | M1.4 |
| [TEST-002](#test-002) | High | Backend test coverage is minimal and one overlap test is tautological | demorag, document-streaming-ingestion-service | VERIFIED_STATIC | M1.2 |
| [TEST-004](#test-004) | High | CI builds only demorag, only for main; no frontend, ingestion, DB, security or evaluation gates | .github/workflows/maven.yml | VERIFIED_STATIC | M1.4 |
| [ARCH-003](#arch-003) | Medium | Duplicated embedding stacks across and within modules | demorag, document-streaming-ingestion-service | VERIFIED_STATIC | M2 |
| [ARCH-004](#arch-004) | Medium | No operational observability | demorag, document-streaming-ingestion-service | VERIFIED_RUNTIME | M3.1 |
| [DEF-006](#def-006) | Medium | Streaming chunker can emit a trailing chunk containing only overlap (duplicate) content | document-streaming-ingestion-service/src/main/java/com/learning/rag/service/StreamingChunkingService.java | VERIFIED_RUNTIME | M1.2 |
| [DEF-007](#def-007) | Medium | Character-based boundaries: hard cuts for scripts without whitespace, 100-char lookback, possible surrogate split, token estimate len/4 | document-streaming-ingestion-service/src/main/java/com/learning/rag/service/StreamingChunkingService.java, ChunkingService.java | VERIFIED_STATIC | M1.2 |
| [DEF-011](#def-011) | Medium | Every processed file leaves an extra copy in input/inprogress/.camel; delete-from-input logic targets the wrong path | document-streaming-ingestion-service/src/main/java/com/learning/rag/route/DocumentIngestionRoute.java | VERIFIED_RUNTIME | M1.2 |
| [DEF-012](#def-012) | Medium | Ingestion failure handling lacks reason capture, retry policy and reprocessing path | document-streaming-ingestion-service/src/main/java/com/learning/rag/route/DocumentIngestionRoute.java | VERIFIED_RUNTIME | M1.2 |
| [DEF-016](#def-016) | Medium | Basic RAG has no context budget and non-deterministic document order | demorag/src/main/java/com/rag/learning/demorag/service/RagService.java | VERIFIED_STATIC | M1.3 |
| [DEF-017](#def-017) | Medium | Similarity semantics assume unit-normalized vectors; threshold 0.3 is uncalibrated and paths differ | demorag/src/main/java/com/rag/learning/demorag/service/ChunkResult.java, ChunkRetrievalService.java, DebugController.java | VERIFIED_RUNTIME | M1.3 |
| [DEF-019](#def-019) | Medium | API contract gaps: untyped maps, no citations/scores, hard-coded feature flags, silent default query | demorag/src/main/java/com/rag/learning/demorag/controller/RagController.java | VERIFIED_STATIC | M1.3 |
| [DEF-022](#def-022) | Medium | Chat UI gaps: basic mode only, no sources, no conversation context, hard-coded API URL, weak a11y | chat-ui | VERIFIED_STATIC | M1.4 |
| [DOC-001](#doc-001) | Medium | README and module docs contain claims contradicted by verification | Readme.md, module ReadMe, MAVEN_STRUCTURE.md | VERIFIED_RUNTIME | M1.4 |
| [PERF-001](#perf-001) | Medium | One sequential provider call per chunk; batch-size setting does not batch | document-streaming-ingestion-service/src/main/java/com/learning/rag/service/EmbeddingService.java | VERIFIED_STATIC | M7 |
| [PERF-002](#perf-002) | Medium | Adjacent-chunk enrichment is an N+1 query pattern | demorag/src/main/java/com/rag/learning/demorag/service/EnhancedRagService.java, ChunkRetrievalService.java | VERIFIED_RUNTIME | M1.3 |
| [PERF-003](#perf-003) | Medium | 'Streaming' readers materialize whole documents for DOCX/XLSX; PDFBox loads full PDF | document-streaming-ingestion-service/src/main/java/com/learning/rag/processor/StreamingDocumentProcessor.java | VERIFIED_STATIC | M6.3 |
| [PERF-004](#perf-004) | Medium | Blocking LLM calls without timeouts or circuit breaking; no streaming to clients | demorag/src/main/java/com/rag/learning/demorag/service/*RagService.java | VERIFIED_STATIC | M1.3 |
| [SEC-003](#sec-003) | Medium | User queries and document content logged by default | demorag, document-streaming-ingestion-service | VERIFIED_STATIC | M1.4 |
| [SEC-005](#sec-005) | Medium | Untrusted file ingestion without size, type or decompression safeguards | document-streaming-ingestion-service | VERIFIED_STATIC | M1.4 |
| [SEC-006](#sec-006) | Medium | Secret and configuration hygiene: default DB credentials, DB port on all interfaces, API key in URL, .env loaded by tests | compose, application.properties, EmbeddingService | VERIFIED_STATIC | M1.4 |
| [SEC-007](#sec-007) | Medium | Public-repository content exposure: third-party PDFs and absolute local paths in stored metadata | document-streaming-ingestion-service/knowledgebase, StreamingIngestionService | VERIFIED_RUNTIME | M1.4 |
| [SEC-008](#sec-008) | Medium | Prompt-injection exposure (direct and indirect) | demorag/rag/system-prompt-template.st, *RagService | VERIFIED_STATIC | M3.1 |
| [SEC-009](#sec-009) | Medium | Raw exception and provider messages returned to clients | demorag/src/main/java/com/rag/learning/demorag/controller/RagController.java | VERIFIED_RUNTIME | M1.3 |
| [TEST-001](#test-001) | Medium | Angular unit tests fail (2/2) | chat-ui | VERIFIED_RUNTIME | M1.4 |
| [TEST-003](#test-003) | Medium | Context-load tests are environment-dependent and start the real file poller | document-streaming-ingestion-service, demorag | VERIFIED_RUNTIME | M1.1 |
| [TEST-005](#test-005) | Medium | Evaluation assets exist but nothing executes them; documented schema differs | synthetic-data/evaluation | VERIFIED_STATIC | M3.1 |
| [ARCH-002](#arch-002) | Low | Dead code and conflicting dependencies | all modules | VERIFIED_RUNTIME | M1.4 |
| [ARCH-005](#arch-005) | Low | Single global corpus: no knowledge-base, collection or tenant model | schema | VERIFIED_STATIC | M3.2 |
| [DEF-018](#def-018) | Low | System prompt renders a stray '$' before the context | demorag/src/main/resources/rag/system-prompt-template.st | VERIFIED_RUNTIME | M1.3 |
| [DEF-020](#def-020) | Low | UTF-8 BOMs in synthetic corpus and evaluation JSON/JSONL | synthetic-data/ | VERIFIED_RUNTIME | M1.2 |
| [DEF-021](#def-021) | Low | Configuration knobs that are ignored or undefined | demorag, document-streaming-ingestion-service | VERIFIED_STATIC | M1.3 |
| [DOC-002](#doc-002) | Low | No engineering standards or agent instructions in the repository | repository | VERIFIED_STATIC | M2 |
| [DOC-003](#doc-003) | Low | Existing PlantUML diagrams partially stale | puml/ | VERIFIED_STATIC | M2 |
| [SEC-010](#sec-010) | Low | CORS policy hard-coded to one dev origin and one endpoint | demorag/src/main/java/com/rag/learning/demorag/config/WebConfig.java | VERIFIED_RUNTIME | M1.4 |

## Details

### DEF-001

**Uncommitted working-tree edits add a UTF-8 BOM to two Java sources; ingestion module no longer compiles**

- **Severity:** Critical
- **Component:** document-streaming-ingestion-service
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `document-streaming-ingestion-service/src/main/java/com/learning/rag/config/EmbeddingConfig.java:1` and `document-streaming-ingestion-service/src/main/java/com/learning/rag/route/DocumentIngestionRoute.java:1` start with bytes EF BB BF (uncommitted change). `mvn clean test` at repo root: `illegal character: '\ufeff'`. Committed HEAD cc3a174 builds. Evidence: `docs/milestones/M0/evidence/logs/mvn-root-clean-test-jdk25.log`, `docs/milestones/M0/evidence/logs/mvn-head-jdk25.log`.
- **Reproduction:** With JDK 25: `mvn -B clean test` from repository root on the current working tree.
- **Impact:** The current local state of the ingestion service cannot be built, tested or run. Any commit of the working tree as-is breaks the build.
- **Recommended remediation:** Remove the BOM (owner's change) and add `.editorconfig` (charset=utf-8, no BOM) plus a CI encoding check; set `project.build.sourceEncoding` explicitly.
- **Proposed milestone:** M1.1
- **Acceptance criteria:** Corrective (baseline prerequisite, ND-1): the baseline merge commit contains no source file starting with a BOM and `mvn -B clean verify` passes from the repository root on JDK 21. Preventive (M1.1): `.editorconfig` (utf-8, no BOM), explicit `project.build.sourceEncoding`, and the M1.1 minimal CI rejects any source file starting with a BOM.
- **Reconciliation (M0 baseline step 1, 2026-12-09):** Treated as a baseline prerequisite (ND-1). Corrective part delivered by draft baseline PR #9 (commits `0d9a276`, `e817ac9`): only the leading 3-byte BOM removed from `EmbeddingConfig.java` and `DocumentIngestionRoute.java`; verified BOM-free at head `54813aa`; isolated JDK 21 reactor build passes (demorag 1, ingestion 19 tests). `origin/main` (`e13f165`) never contained the BOMs: the defect existed only in uncommitted working-tree edits. **Not closed:** the finding is counted once, in M1.1, and closed once, at M1.1 acceptance, after PR #9 is merged and the preventive controls exist. Original AC: `mvn -B clean verify` succeeds from repository root on the working tree; CI rejects source files starting with a BOM.
- **Reconciliation (M0 post-merge verification, 2026-12-09):** Corrective part merged: PR #9 merged as `1d368d2` (tree `b5eff11`, identical to the reviewed head `a7b9475`). Leading bytes of all 9 changed files at the merge commit checked: none starts with EF BB BF; `EmbeddingConfig.java` and `DocumentIngestionRoute.java` start with `package`. Isolated JDK 21 `mvn -B -o clean verify` on `git archive 1d368d2` passes (demorag 1, ingestion 29). The corrective AC part is met. **Still not closed:** the preventive part (`.editorconfig`, explicit `project.build.sourceEncoding`, BOM check in minimal CI) stays in M1.1, where the finding is counted and closed once.

### DEF-002

**Schema init fails: HNSW index on vector(3072) exceeds pgvector's 2000-dimension index limit**

- **Severity:** Critical
- **Component:** document-streaming-ingestion-service/init.sql, docker-compose.yaml
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `document-streaming-ingestion-service/init.sql:34-36`. Disposable `ankane/pgvector:latest` (PostgreSQL 15.4, pgvector 0.5.1): `ERROR: column cannot have more than 2000 dimensions for hnsw index`; container exits (code 3) on first boot. After restart, tables exist but the HNSW index and `chunks_document_id_idx`/`document_master_filename_idx` are missing; retrieval plan is Seq Scan + Sort. pgvector 1.0.0 (pgvector/pgvector:pg17) rejects the same DDL for both HNSW and IVFFlat with hint `Use halfvec or binary quantization`. Evidence: `docs/milestones/M0/evidence/logs/ankane-init.log`, `ankane-after-restart.log`, `ankane-explain.log`, `c1-pgvector-pg17.log`.
- **Reproduction:** `docker compose up -d` in the ingestion module on an empty volume; observe container exit; `docker start` it again and run `\d document_chunks`.
- **Impact:** First-run setup fails; after a restart the system runs silently without any ANN index (exact O(N) scan), contradicting README claims. Partial schema state differs between environments.
- **Recommended remediation:** Human decision C1 (see PROPOSED_TARGET_ARCHITECTURE §C1). Recommended: pinned pgvector >= 0.8 image, Flyway baseline, keep `vector(3072)` storage, add `halfvec(3072)` expression HNSW index for candidate retrieval with exact full-precision re-ranking; alternative: exact search only until corpus size justifies ANN.
- **Proposed milestone:** M1.1
- **Acceptance criteria:** Fresh environment initializes with zero errors; `vector(3072)` full-precision storage retained; `halfvec(3072)` expression HNSW index present and used (EXPLAIN shows Index Scan for the ANN candidate query); candidate count, final top-K and `hnsw.ef_search` independently configurable with `ef_search` ≥ candidate count; exact full-precision cosine reranking of candidates; exact-search reference path retained and benchmarked: recall@k of ANN+rerank vs exact reported on generated vectors at several `ef_search`/candidate settings (real-corpus recall in M1.3 under HD-16); migration validated (additive, no table rewrite, documented rollback).
- **Reconciliation (M0 baseline step 1, 2026-12-09):** HD-01 APPROVED: preserve 3072-dim embeddings; halfvec HNSW approximate candidate retrieval with exact full-precision cosine reranking, configurable candidate count and ef_search, exact-search benchmarking and migration validation (M1.1). AC reworded from 'synthetic corpus' to generated vectors because real-corpus recall needs paid embedding calls (HD-16, not before M1.3). Original AC: Fresh environment initializes with zero errors; index present and used (EXPLAIN shows Index Scan for the ANN query form); exact-vs-ANN recall@10 reported on the synthetic corpus.

### ARCH-001

**Deprecated, unpinned database image and no schema migration tooling**

- **Severity:** High
- **Component:** document-streaming-ingestion-service/docker-compose.yaml, init.sql
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `ankane/pgvector:latest` (image created 2023-10-11; PostgreSQL 15.4, pgvector 0.5.1); schema only via docker-entrypoint first-boot script; Hibernate `ddl-auto=none`; `demorag/compose.yaml` is empty; `pgsql_reference.txt` contains unguarded DELETE/TRUNCATE statements.
- **Reproduction:** `docker image inspect ankane/pgvector:latest`.
- **Impact:** Non-reproducible environments; no upgrade path for existing databases; easy accidental data loss.
- **Recommended remediation:** Pinned `pgvector/pgvector:<pg>-<ver>` image, Flyway migrations owned by one module, single root compose file, remove or fence destructive scripts.
- **Proposed milestone:** M1.1
- **Acceptance criteria:** `docker compose up` from repo root yields a migrated schema; Flyway history table present; image pinned by version (and digest in CI).
- **Reconciliation (M0 baseline step 1, 2026-12-09):** HD-04 APPROVED: centralized, independently executable Flyway `database-migrations` module as the one authoritative schema owner; services validate only. Existing databases are adopted explicitly, only after validation (conformance check) and backup; no permanent `baselineOnMigrate`. Database adoption and legacy schema assessment are in M1.1. ND-3: the legacy volume and all its data and embeddings are preserved.

### DEF-003

**Java toolchain not enforced; build fails on JDK 27 despite README 'Java 21 or higher'**

- **Severity:** High
- **Component:** root pom.xml, Readme.md
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** JDK 27: `Fatal error compiling: java.lang.ExceptionInInitializerError: com.sun.tools.javac.tree.EndPosTable` (Lombok). JDK 25 builds. No JDK 21 installed on the assessment host. No maven-enforcer rules. Evidence: `docs/milestones/M0/evidence/logs/mvn-head-jdk27.log`.
- **Reproduction:** `mvn -B clean test` with JAVA_HOME pointing to JDK 27.
- **Impact:** Non-reproducible builds across developer machines; documentation is inaccurate.
- **Recommended remediation:** Add maven-enforcer `requireJavaVersion` and `requireMavenVersion`; commit Maven wrapper consistently (currently gitignored yet tracked); document supported JDK range; decide JDK 21 vs 25 LTS.
- **Proposed milestone:** M1.1
- **Acceptance criteria:** Maven Enforcer `requireJavaVersion` range `[21,22)`: a build on any other JDK fails fast with an enforcer message; the build on JDK 21 passes in the M1.1 minimal CI.
- **Reconciliation (M0 baseline step 1, 2026-12-09):** HD-02 APPROVED: Java 21 is the supported build, test and runtime baseline. Permanent enforcement in M1.1 with Maven Enforcer range `[21,22)` (not `[21,26)` as proposed in M0.1). Original AC: Build on an unsupported JDK fails fast with an enforcer message; build on the supported JDK passes in CI.

### DEF-004

**Embedding dimension is defined in six places; committed entity declares vector(768) vs schema vector(3072)**

- **Severity:** High
- **Component:** document-streaming-ingestion-service, demorag, synthetic-data
- **Verification status:** VERIFIED_STATIC
- **Evidence:** HEAD `document-streaming-ingestion-service/src/main/java/com/learning/rag/entity/DocumentChunk.java:39` = `vector(768)` (working tree changes it to 3072, uncommitted); `init.sql:21`; `embedding.dimension` in both `application.properties`; `spring.ai.vectorstore.pgvector.dimensions=3072` (`demorag/src/main/resources/application.properties:47`); `synthetic-data/evaluation/eval-config.json`. A dimension mismatch only logs a warning (`EmbeddingService.java:146-148`).
- **Reproduction:** Compare values; `git show cc3a174:{ING_J}/entity/DocumentChunk.java`.
- **Impact:** Silent drift between code and schema; wrong-dimension vectors are only warned about, then fail at insert/query time.
- **Recommended remediation:** Single embedding-profile definition (dimension, model, normalization, task type) persisted with each embedding; fail fast on mismatch at startup and at write time.
- **Proposed milestone:** M1.1
- **Acceptance criteria:** One configuration source for dimension; startup check compares profile to column type; mismatched vector rejected with a classified error (unit + integration test).
- **Reconciliation (M0 baseline step 1, 2026-12-09):** Severity and classification unchanged (High, VERIFIED_STATIC). Environmental evidence added: the preserved legacy volume `document-streaming-ingestion-service_postgres_data` (created 2026-02-19, PostgreSQL 15 / pgvector 0.5.1) predates the 768 → 3072 switch and probably holds `vector(768)`; not inspected (ND-3). The read-only legacy schema assessment is allocated to M1.1. Baseline PR #9 aligns the entity mapping to `vector(3072)` (partial).

### DEF-005

**Streaming chunker drops the configured overlap whenever one read buffer yields several chunks**

- **Severity:** High
- **Component:** document-streaming-ingestion-service/src/main/java/com/learning/rag/service/StreamingChunkingService.java
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `StreamingChunkingService.java:36-67`: overlap is re-prepended only when the remaining buffer is < CHUNK_SIZE/2 (line 60); otherwise it is overwritten on the next iteration. Probe on 30k chars of unique text: 28 of 30 consecutive pairs have 0 overlap (in-memory ChunkingService: 0 of 37). Real synthetic file `incident-reports.md` ingested through the full route: stored chunk 0→1 overlap = 0. Existing tests do not assert overlap. Evidence: `docs/milestones/M0/evidence/logs/m0-ingestion-harness.log` (M0PROBE / storedOverlap lines).
- **Reproduction:** Run `{EV}/harness/M0ChunkingProbeTest.java` (scratch-only) or ingest any document > 8 KB and compare consecutive chunks.
- **Impact:** Answers spanning chunk boundaries lose context; Enhanced RAG's adjacent-chunk logic partly compensates but at extra cost; chunking comparisons in later milestones would be invalid.
- **Recommended remediation:** Rewrite the loop so every emitted chunk (except the first) begins with the configured overlap from the previous chunk; property-based tests for coverage and overlap invariants.
- **Proposed milestone:** M1.2
- **Acceptance criteria:** For generated and real corpora: 100% of consecutive same-document pairs overlap by configured size ± boundary adjustment; reconstructed text (minus overlaps) equals normalized source; tests fail on current implementation.

### DEF-008

**@Transactional self-invocation: per-chunk REQUIRES_NEW never applies; whole document runs in one long transaction**

- **Severity:** High
- **Component:** document-streaming-ingestion-service/src/main/java/com/learning/rag/service/StreamingIngestionService.java
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `processAndSaveChunk` (line 111) and `updateDocumentMetadata` (line 145) are called via `this` from `ingestDocumentStreaming` (lines 77, 94) so Spring proxies are bypassed. Runtime-consistent: a simulated embedding failure on a later chunk rolled back the document and all earlier chunks (harness `after-mid-failure`). `flush()` without `clear()` (line 139) keeps every chunk entity (3072-float vector) in the persistence context; a DB connection is held across all remote embedding calls.
- **Reproduction:** Harness test `midDocumentEmbeddingFailure`; or enable `org.springframework.transaction` TRACE logging.
- **Impact:** Memory claims in README not met for large documents; long-held DB connections/locks during slow provider calls; code comments are misleading. Outcome (all-or-nothing) is acceptable but accidental.
- **Recommended remediation:** Decide explicit ingestion semantics: staged ingestion (document status PENDING→READY), embed outside DB transactions in batches, short write transactions, entity manager clearing; or explicit all-or-nothing with compensating cleanup.
- **Proposed milestone:** M1.2
- **Acceptance criteria:** Documented and tested transaction semantics; heap stays bounded (< configured limit) when ingesting a generated 50 MB text file with mocked embeddings; no transaction spans a provider call.
- **Reconciliation (M0 baseline step 1, 2026-12-09):** Evidence classification VERIFIED_STATIC → VERIFIED_RUNTIME (M0.1 §5.3): the M0 ingestion harness scenario `after-mid-failure` (`evidence/logs/m0-ingestion-harness.log`) shows the runtime behaviour. Original M0 classification: VERIFIED_STATIC.

### DEF-009

**Empty or whitespace-only documents are recorded as successful ingestions with zero chunks and archived**

- **Severity:** High
- **Component:** document-streaming-ingestion-service/src/main/java/com/learning/rag/service/StreamingIngestionService.java, route
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** Harness `emptyFile`: `empty.txt` (3 spaces) → `document_master` row with total_chunks=0, file moved to archive. The non-streaming `IngestionService` rejects empty content (line 47-49) but is unused. Evidence: `docs/milestones/M0/evidence/logs/m0-ingestion-harness.log` (after-empty).
- **Reproduction:** Drop a whitespace-only .txt into the input folder.
- **Impact:** Silent data-quality failures (e.g. scanned PDFs without text) look successful; filename is then permanently blocked by the uniqueness rule.
- **Recommended remediation:** Reject documents with no extractable text with an explicit status and reason; route to failure.
- **Proposed milestone:** M1.2
- **Acceptance criteria:** Empty and image-only inputs end in FAILED status with reason `NO_EXTRACTABLE_TEXT`; no document row in READY state.

### DEF-010

**Filename is the document identity: no content hash, no update/version path, collisions across folders**

- **Severity:** High
- **Component:** document-streaming-ingestion-service/init.sql, StreamingIngestionService
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `UNIQUE(filename)` (`init.sql:12`), `existsByFilename` check (`StreamingIngestionService.java:43`). Harness `duplicateFilenameIsRejected`: a changed file with an existing name went to failure; DB unchanged; no hash stored. Evidence: `docs/milestones/M0/evidence/logs/m0-ingestion-harness.log`.
- **Reproduction:** Ingest `a.md`, edit it, ingest again.
- **Impact:** Corrected documents cannot be re-ingested without manual DB deletion; identical content under different names is duplicated.
- **Recommended remediation:** M1.2: store SHA-256 content hash, explicit duplicate policy (skip identical, reject or replace changed) with audit; M6.1: full versioning.
- **Proposed milestone:** M1.2
- **Acceptance criteria:** Identical content (any filename) is detected via hash; changed content with same name follows the configured policy; covered by integration tests.

### DEF-013

**Technical failures are reported as 'no relevant information' (error masking)**

- **Severity:** High
- **Component:** demorag/src/main/java/com/rag/learning/demorag/service/RagService.java, EnhancedRagService.java
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `RagService.retrieveRelevantChunks` and `EnhancedRagService.retrieveRelevantChunks` catch all exceptions and return an empty list (`RagService.java:136-139`, `EnhancedRagService.java:120-123`). Harness: embedding-provider failure and database failure produce a prompt byte-identical to the genuine no-evidence prompt; `POST /api/rag/v1/ask` returns HTTP 200. Evidence: `docs/milestones/M0/evidence/logs/m0-retrieval-harness.log` (errorClassification, httpContracts).
- **Reproduction:** Harness `errorClassification`; or stop PostgreSQL and call `/api/rag/v1/ask`.
- **Impact:** Outages appear as unanswerable questions; monitoring, evaluation (abstention accuracy) and user trust are corrupted.
- **Recommended remediation:** Typed error taxonomy (NO_EVIDENCE, EMBEDDING_PROVIDER_ERROR, GENERATION_PROVIDER_ERROR, DATABASE_UNAVAILABLE, TIMEOUT, INVALID_CONFIGURATION, INVALID_QUERY, UNAUTHORIZED) mapped to HTTP status and a stable error code; only NO_EVIDENCE yields an abstention answer.
- **Proposed milestone:** M1.3
- **Acceptance criteria:** Each failure class produces its documented HTTP status and error code in controller tests; abstention responses only for NO_EVIDENCE.

### DEF-014

**No-evidence and error paths make an extra paid LLM call and embed the raw user query into an instruction prompt**

- **Severity:** High
- **Component:** demorag/src/main/java/com/rag/learning/demorag/service/RagService.java, EnhancedRagService.java
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `generateNoContextResponse` / `generateErrorResponse` (`RagService.java:185-211`, `EnhancedRagService.java:267-284`) send an apology text containing the user query (and exception message) to Gemini as a user message without the system prompt. Harness: 4 failed/no-evidence requests → 4 LLM calls. Evidence: `docs/milestones/M0/evidence/logs/m0-retrieval-harness.log`.
- **Reproduction:** Harness `errorClassification` (counts LLM calls).
- **Impact:** Cost for zero-value calls, non-deterministic abstention text (untestable), prompt-injection surface, exception details forwarded to a third party.
- **Recommended remediation:** Return a deterministic, templated abstention/error payload without calling the LLM.
- **Proposed milestone:** M1.3
- **Acceptance criteria:** Zero LLM calls for NO_EVIDENCE and technical-error paths (verified with a mocked chat model); deterministic abstention text.

### DEF-015

**Enhanced RAG context assembly lets adjacent chunks displace higher-ranked evidence**

- **Severity:** High
- **Component:** demorag/src/main/java/com/rag/learning/demorag/service/EnhancedRagService.java
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `buildOptimalContext` (lines 185-248) orders documents by best similarity, then chunks by index; adjacent chunks (similarity 0) of the first document precede matched chunks of other documents and consume the 8000-char budget. Harness (3 matched chunks with similarity ≈0.57 in 3 documents): prompt contained A0, A1, A2, B3 — matched chunks B4 and C2 were dropped. Evidence: `docs/milestones/M0/evidence/logs/m0-retrieval-harness.log`.
- **Reproduction:** Harness `basicVsEnhancedContext`.
- **Impact:** Enhanced mode can answer worse than Basic mode on multi-document questions; budget is measured in characters, not tokens.
- **Recommended remediation:** Budget by tokens; admit matched chunks first in rank order, then adjacent chunks while budget remains; render in reading order afterwards; configurable adjacency window.
- **Proposed milestone:** M1.3
- **Acceptance criteria:** All top-K matched chunks that individually fit the budget are present in the context before any adjacent chunk (unit test with the harness scenario).

### SEC-001

**No authentication, authorization or rate limiting on any endpoint (cost-abuse exposure)**

- **Severity:** High
- **Component:** demorag
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** No Spring Security dependency; all `/api/**` endpoints answered without credentials in the harness; each request can trigger paid embedding + generation calls.
- **Reproduction:** Harness `httpContracts`.
- **Impact:** Anyone who can reach port 8081 can consume provider quota and read all document content via answers.
- **Recommended remediation:** M1.4: bind to localhost by default, optional static API key, request rate limiting and per-request token caps; M3.2: OIDC (Keycloak) with KB-scoped authorization.
- **Proposed milestone:** M1.4
- **Acceptance criteria:** Unauthenticated request to `/api/rag/**` returns 401 when security is enabled (default in non-dev profiles); rate limit returns 429.

### SEC-002

**Unauthenticated debug endpoints expose internals, document content and a write path**

- **Severity:** High
- **Component:** demorag/src/main/java/com/rag/learning/demorag/controller/DebugController.java
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `GET /api/debug/config` returned 200 with vector-store class names (harness). `GET /api/debug/search` returns 200-char content previews and metadata and triggers provider embedding calls; `POST /api/debug/add-test-document` writes through Spring AI PgVectorStore into `document_chunks` (static; likely fails on id/NOT NULL constraints and still incurs an embedding call). Error responses include `e.toString()` (line 72).
- **Reproduction:** `curl http://localhost:8081/api/debug/config`.
- **Impact:** Information disclosure; unauthenticated writes; cost abuse.
- **Recommended remediation:** Remove DebugController or restrict to a `dev` profile bound to localhost.
- **Proposed milestone:** M1.1
- **Acceptance criteria:** With default profile, `/api/debug/**` returns 404; controller absent from production artifact.
- **Reconciliation (M0 baseline step 1, 2026-12-09):** Milestone M1.4 → M1.1. Security correction moved to M1.1 (M-1): unauthenticated write path into `document_chunks` bypasses the single schema owner (HD-04); profile-gate with `@Profile("dev")`. AC-M1.4-01 moves with it.

### SEC-004

**Known-vulnerable dependencies (Java and npm); milestone Spring AI in use**

- **Severity:** High
- **Component:** all modules
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** OSV query of 269 resolved runtime artifacts: 26 with published advisories, incl. tomcat-embed-core 10.1.46 (20), spring-webmvc 6.2.11 (13), jackson-databind 2.19.2 (12), spring-ai-* 1.1.0-M3 (milestone), commons-compress 1.24.0, poi-ooxml 5.2.5, camel-support 4.2.0, postgresql 42.7.7, logback-core 1.5.18. `npm audit`: 57 (4 critical, 36 high, 16 moderate, 1 low) incl. @angular/core 20.3.6 (high). Applicability not triaged in M0. Evidence: `docs/milestones/M0/evidence/logs/osv-java.txt`, `npm-audit.json`.
- **Reproduction:** Re-run `{EV}/scripts/osv.py`; `npm audit` in chat-ui.
- **Impact:** Exposure to known CVEs; milestone library has no long-term support.
- **Recommended remediation:** Upgrade Spring Boot patch line, Spring AI GA, Camel 4.x LTS, POI/commons-compress, Angular patch; add Dependabot/OSV-Scanner + OWASP dependency-check gate.
- **Proposed milestone:** M1.4
- **Acceptance criteria:** No Critical/High advisories applicable to runtime dependencies (triaged report); CI fails on new High+ advisories.
- **Reconciliation (M0 baseline step 1, 2026-12-09):** Split (primary milestone unchanged, M1.4): SEC-004a Spring Boot 3.5.x patch + Spring AI GA at the beginning of M1.3, subject to risk-based earlier remediation if a triaged advisory is exploitable in this system; SEC-004b remaining upgrades and the scan gate in M1.4. Upgrade choices remain HD-08 (deferred, before M1.3).

### TEST-002

**Backend test coverage is minimal and one overlap test is tautological**

- **Severity:** High
- **Component:** demorag, document-streaming-ingestion-service
- **Verification status:** VERIFIED_STATIC
- **Evidence:** demorag: only `contextLoads`. Ingestion: `ChunkingServiceTest.chunkText_consecutiveChunksOverlap` asserts `contains(...) || chunks.get(1).length() > 0` (lines 79-81) — always true; `StreamingChunkingServiceTest` never checks overlap (missed DEF-005); no DB integration tests; no controller tests.
- **Reproduction:** Static.
- **Impact:** Defects DEF-005/013/015 shipped undetected.
- **Recommended remediation:** Unit tests for context builders, error mapping, chunk invariants (property-based); Testcontainers integration tests for schema, ingestion and retrieval; controller contract tests.
- **Proposed milestone:** M1.2
- **Acceptance criteria:** Each M1 finding has at least one failing-before/passing-after test; JaCoCo line coverage reported (target set in M2).

### TEST-004

**CI builds only demorag, only for main; no frontend, ingestion, DB, security or evaluation gates**

- **Severity:** High
- **Component:** .github/workflows/maven.yml
- **Verification status:** VERIFIED_STATIC
- **Evidence:** Single job `build-demorag` runs `mvn -B package` in `./demorag` on push/PR to main; dependency-graph submission is the only security step; current branch `cleanup/blog-prep` not covered.
- **Reproduction:** Static.
- **Impact:** Ingestion module, Angular app and schema can break unnoticed.
- **Recommended remediation:** Matrix CI: root reactor `verify`, Angular build+test, Testcontainers schema/integration, OSV/dependency-check, secret scan, BOM/encoding check; evaluation smoke from M4.
- **Proposed milestone:** M1.4
- **Acceptance criteria:** CI runs all modules and the frontend on every PR; failing any gate blocks merge.
- **Reconciliation (M0 baseline step 1, 2026-12-09):** Split (primary milestone unchanged, M1.4): TEST-004a minimal CI in M1.1 (root reactor build and tests on JDK 21 for every PR and branch, BOM check, no secrets, no egress); TEST-004b full CI matrix in M1.4. Current coverage reconfirmed 2026-12-09: the only workflow builds `demorag` only (PR #9 check 'Build Demo RAG Service').
- **Reconciliation (M0 post-merge verification, 2026-12-09):** Post-merge: GitHub Actions run 48374075266 on `main` @ `1d368d2` (push) succeeded, but it ran only the `build-demorag` job (`mvn -B package` in `demorag/`). The ingestion module, including the DEF-012 tests, still has **no GitHub CI coverage**; it was verified only by the isolated local JDK 21 reactor run. Allocation unchanged (TEST-004a M1.1, TEST-004b M1.4).

### ARCH-003

**Duplicated embedding stacks across and within modules**

- **Severity:** Medium
- **Component:** demorag, document-streaming-ingestion-service
- **Verification status:** VERIFIED_STATIC
- **Evidence:** Copy-pasted `EmbeddingService`/`EmbeddingConfig` in both modules; demorag additionally auto-configures Spring AI GoogleGenAI embedding + PgVectorStore used only by DebugController; queries and documents use different code paths and no task type (RETRIEVAL_QUERY vs RETRIEVAL_DOCUMENT).
- **Reproduction:** Static.
- **Impact:** Query/document embedding drift; double maintenance.
- **Recommended remediation:** Shared `rag-core` library (embedding profile, provider adapter, normalization) in M2/M7.
- **Proposed milestone:** M2
- **Acceptance criteria:** One embedding implementation used by ingestion and query paths (architecture test).

### ARCH-004

**No operational observability**

- **Severity:** Medium
- **Component:** demorag, document-streaming-ingestion-service
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** No actuator (`/actuator/health` → 404 in harness); `/api/rag/v1/health` returns static UP without checking DB or provider; ingestion service has no HTTP health; no metrics or tracing; only `processingTimeMs`.
- **Reproduction:** Harness `httpContracts`.
- **Impact:** Cannot measure latency percentiles, error rates or cost; outages invisible.
- **Recommended remediation:** M3: Actuator health (DB, provider config), Micrometer metrics, OpenTelemetry traces, structured logs with correlation id.
- **Proposed milestone:** M3.1
- **Acceptance criteria:** Health reflects DB outage (DOWN within 10 s); P50/P95/P99 latency and error-rate metrics exported.
- **Reconciliation (M0 baseline step 1, 2026-12-09):** Milestone M3 → M3.1. Umbrella M3 is split; full observability allocated to M3.1. A mandatory minimum slice ARCH-004a (actuator liveness/readiness with DB check, basic request count, error and latency metrics) is delivered in M1.4 (approved roadmap modification).

### DEF-006

**Streaming chunker can emit a trailing chunk containing only overlap (duplicate) content**

- **Severity:** Medium
- **Component:** document-streaming-ingestion-service/src/main/java/com/learning/rag/service/StreamingChunkingService.java
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** When the final in-loop chunk exhausts the buffer, lines 60-65 set buffer = overlap + '' and lines 71-77 emit it as a final chunk. Probe: 4000-character text without whitespace → 5 chunks, last chunk 200 chars = tail of chunk 4. Evidence: `docs/milestones/M0/evidence/logs/m0-ingestion-harness.log` (streaming/cjk-no-whitespace).
- **Reproduction:** Stream a text whose length is an exact multiple of 1000 with no sentence boundaries.
- **Impact:** Duplicate embeddings (cost), duplicate retrieval hits, skewed evaluation metrics.
- **Recommended remediation:** Track whether any new (non-overlap) content was appended before emitting the final chunk.
- **Proposed milestone:** M1.2
- **Acceptance criteria:** No emitted chunk is a substring of its predecessor in property-based tests.

### DEF-007

**Character-based boundaries: hard cuts for scripts without whitespace, 100-char lookback, possible surrogate split, token estimate len/4**

- **Severity:** Medium
- **Component:** document-streaming-ingestion-service/src/main/java/com/learning/rag/service/StreamingChunkingService.java, ChunkingService.java
- **Verification status:** VERIFIED_STATIC
- **Evidence:** `findChunkBoundary` (lines 87-120) falls back to an exact char position; CJK probe shows cuts at exactly 1000 chars. A fallback cut at an odd UTF-16 index can split a surrogate pair (not reproduced in M0 probe). `estimateTokenCount` = length/4 (line 125-127) is stored as `token_count`.
- **Reproduction:** Stream emoji-dense text with an odd prefix length; inspect chunk boundaries.
- **Impact:** Corrupted characters in rare cases; token counts unsuitable for token budgeting or cost accounting.
- **Recommended remediation:** Use `BreakIterator`/ICU sentence and grapheme boundaries; tokenizer-aware sizing (M6.2).
- **Proposed milestone:** M1.2
- **Acceptance criteria:** No chunk starts with a low surrogate or ends with a high surrogate in fuzz tests (10k random Unicode inputs).

### DEF-011

**Every processed file leaves an extra copy in input/inprogress/.camel; delete-from-input logic targets the wrong path**

- **Severity:** Medium
- **Component:** document-streaming-ingestion-service/src/main/java/com/learning/rag/route/DocumentIngestionRoute.java
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `preMove=inprogress` + default `noop=false` → Camel moves the consumed file to `inprogress/.camel` after the exchange; success/error handlers (lines 60-67, 75-82) try to delete `input/<name>`, which no longer exists. Harness shows a `.camel` copy for every file; the pre-existing local folder holds 29 such copies. Evidence: `docs/milestones/M0/evidence/logs/m0-ingestion-harness.log`.
- **Reproduction:** Ingest any file and list `input/inprogress/.camel`.
- **Impact:** Unbounded disk growth and untracked duplicate copies of potentially sensitive documents.
- **Recommended remediation:** Use Camel `move`/`moveFailed` options instead of manual copies, or `delete=true` after archiving; remove dead delete code.
- **Proposed milestone:** M1.2
- **Acceptance criteria:** After ingesting N files, exactly N files exist in archive/failure and none remain under input/ (integration test).

### DEF-012

**Ingestion failure handling lacks reason capture, retry policy and reprocessing path**

- **Severity:** Medium
- **Component:** document-streaming-ingestion-service/src/main/java/com/learning/rag/route/DocumentIngestionRoute.java
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `onException(Exception.class).handled(true)` (lines 26-29) only logs and copies to failure; no DB status, no reason, no redelivery policy; linear provider retry exists inside EmbeddingService (lines 58-85). Harness: corrupt PDF and mid-document failures produce only a file in `failure/`.
- **Reproduction:** Harness tests `corruptPdf`, `midDocumentEmbeddingFailure`.
- **Impact:** Operators cannot tell why a document failed or safely retry it.
- **Recommended remediation:** Persist ingestion job records (status, error class, message, attempt count); classify retryable vs permanent errors; retry endpoint/command.
- **Proposed milestone:** M1.2
- **Acceptance criteria:** Each failed file has a job record with error classification; a retryable failure can be re-run idempotently.
- **Reconciliation (M0 baseline step 1, 2026-12-09):** Baseline PR #9 obligation: `StreamingDocumentProcessor.getDocxReader` no longer uses try-with-resources, so a corrupt DOCX that makes `new XWPFDocument(fis)` (or text extraction) throw leaks the `FileInputStream`; `main` closed it in that path (minor failure-path regression; same pattern already in `getXlsxReader`). Corrective obligation in M1.2: close parser input streams on constructor or extraction failure (test with a corrupt DOCX and XLSX).
- **Reconciliation (M0 post-merge verification, 2026-12-09):** DOCX part of the PR #9 obligation corrected before merge (independent review CHANGES_REQUIRED → commit `a7b9475`, merged in `1d368d2`): `getDocxReader` now closes the `FileInputStream`, `XWPFDocument` and extractor on constructor, extraction or cleanup failure, preserves the original exception (cleanup failures suppressed), and `DocxStreamReader.close()` closes all three even if one close fails. Ten DOCX regression tests in `StreamingDocumentProcessorTest` (13 tests in total) all executed and passed in the post-merge isolated JDK 21 run (Surefire XML). Tests build DOCX fixtures with `java.util.zip` (see ARCH-002 post-merge note). Verified in a Linux container only; Windows file-handle release (the original motivation) was not verified natively on Windows. **Remaining in M1.2 (unchanged):** the same failure-path leak in `getXlsxReader` (XLSX resource management, test with a corrupt XLSX), and this finding's original scope (job records, error classification, retry). Not closed.

### DEF-016

**Basic RAG has no context budget and non-deterministic document order**

- **Severity:** Medium
- **Component:** demorag/src/main/java/com/rag/learning/demorag/service/RagService.java
- **Verification status:** VERIFIED_STATIC
- **Evidence:** `buildContextFromChunks` (lines 146-180) groups with `Collectors.groupingBy` (HashMap, unordered) and appends every chunk without a length limit.
- **Reproduction:** Static; order depends on HashMap iteration of document ids.
- **Impact:** Prompt size grows with top-K and chunk size (cost/latency, context-window errors); ordering not reproducible across runs/JVMs, harming evaluation stability.
- **Recommended remediation:** Shared, deterministic context builder with token budget used by both strategies (keeping Basic semantics otherwise).
- **Proposed milestone:** M1.3
- **Acceptance criteria:** Identical inputs produce byte-identical prompts across runs; prompt token count never exceeds the configured budget.

### DEF-017

**Similarity semantics assume unit-normalized vectors; threshold 0.3 is uncalibrated and paths differ**

- **Severity:** Medium
- **Component:** demorag/src/main/java/com/rag/learning/demorag/service/ChunkResult.java, ChunkRetrievalService.java, DebugController.java
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `similarity = -(embedding <#> q)` = dot product (`ChunkResult.java:36-38`), equal to cosine only for unit vectors. No normalization or norm check anywhere; Gemini embeddings at reduced output dimensions are documented by the provider as not normalized. Disposable DB with synthetic unit vectors: self-match similarity 1.0000, unrelated ≈0.02. Threshold 0.3 (`demorag/src/main/resources/application.properties:55`) vs 0.5 in `DebugController.java:53` (Spring AI path). Calibration on real Gemini embeddings is BLOCKED (no paid-call authorization).
- **Reproduction:** Harness `similarityScores`.
- **Impact:** Thresholds are not comparable across embedding profiles; a profile change can silently filter everything or nothing.
- **Recommended remediation:** Normalize (or verify norm) at write and query time; store profile; calibrate thresholds per profile from evaluation data; prefer rank-based cut-offs until calibrated.
- **Proposed milestone:** M1.3
- **Acceptance criteria:** Vectors stored and queried are unit-norm within 1e-3 (tested); threshold documented per embedding profile with calibration evidence (M3).

### DEF-019

**API contract gaps: untyped maps, no citations/scores, hard-coded feature flags, silent default query**

- **Severity:** Medium
- **Component:** demorag/src/main/java/com/rag/learning/demorag/controller/RagController.java
- **Verification status:** VERIFIED_STATIC
- **Evidence:** Responses are `Map<String,Object>` (lines 35-153); no sources, chunk ids or scores returned; `features` always true (lines 88-92) regardless of `fetch-adjacent-chunks`; GET endpoints default `query` to 'What is RAG?' (lines 36, 69) so a missing parameter triggers a paid call; POST `enhanced` is a string; no OpenAPI.
- **Reproduction:** Static; `GET /api/rag/v1/ask` without parameters.
- **Impact:** Clients cannot show evidence; evaluation of citations impossible; contract evolution risky.
- **Recommended remediation:** Typed DTOs + OpenAPI; additive v1 fields (sources[], retrievalMode, errorCode) keeping existing fields; reject missing query with 400.
- **Proposed milestone:** M1.3
- **Acceptance criteria:** Existing fields unchanged (contract test against recorded v1 responses); new optional fields documented in OpenAPI; missing query → 400.

### DEF-022

**Chat UI gaps: basic mode only, no sources, no conversation context, hard-coded API URL, weak a11y**

- **Severity:** Medium
- **Component:** chat-ui
- **Verification status:** VERIFIED_STATIC
- **Evidence:** `chat-ui/src/app/services/chat.ts:37` always POSTs `{query}` (Enhanced mode unreachable); no source display; history not sent; `environment.prod.ts` not wired via fileReplacements and both point to `http://localhost:8081`; `@for ... track message.timestamp` (`app.html:16`) may collide; no `aria-live` region for new messages; production build succeeds (`ng-build.log`).
- **Reproduction:** Static; build in scratch copy.
- **Impact:** Existing backend capabilities not reachable from UI; accessibility issues.
- **Recommended remediation:** Preserve current UI; add mode selector and sources panel in M3; fix environment wiring and track key in M1.4.
- **Proposed milestone:** M1.4
- **Acceptance criteria:** Production build uses environment.prod; message list uses a unique id; axe-core scan has no critical violations.

### DOC-001

**README and module docs contain claims contradicted by verification**

- **Severity:** Medium
- **Component:** Readme.md, module ReadMe, MAVEN_STRUCTURE.md
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** 'Java 21 or higher' (fails on 27); HNSW index presented as working (fails); 'context-load tests for both services' implies DB verification (they pass without DB); streaming/memory claims (DEF-008/PERF-003); eval record example schema mismatch; sample API queries reference Spark/Kafka content.
- **Reproduction:** Compare README to evidence logs.
- **Impact:** Misleading for users and blog readers.
- **Recommended remediation:** Update docs after M1 fixes; generate API docs from OpenAPI.
- **Proposed milestone:** M1.4
- **Acceptance criteria:** Every setup command in README executed successfully in CI or a documented smoke script.

### PERF-001

**One sequential provider call per chunk; batch-size setting does not batch**

- **Severity:** Medium
- **Component:** document-streaming-ingestion-service/src/main/java/com/learning/rag/service/EmbeddingService.java
- **Verification status:** VERIFIED_STATIC
- **Evidence:** `generateEmbeddings` (lines 174-192) loops calling `generateEmbedding` per text; streaming ingestion calls it per chunk; no `batchEmbedContents`; no 429-aware backoff (linear `retryDelayMs * retries`).
- **Reproduction:** Static.
- **Impact:** Ingestion throughput bounded by round-trip latency; quota exhaustion on large corpora.
- **Recommended remediation:** Provider batch API, bounded concurrency, rate limiting, exponential backoff with jitter honoring Retry-After.
- **Proposed milestone:** M7
- **Acceptance criteria:** Ingestion throughput (chunks/s) improves by a measured factor with batch size N on the benchmark corpus; 429 responses back off per Retry-After.

### PERF-002

**Adjacent-chunk enrichment is an N+1 query pattern**

- **Severity:** Medium
- **Component:** demorag/src/main/java/com/rag/learning/demorag/service/EnhancedRagService.java, ChunkRetrievalService.java
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `enrichWithAdjacentChunks` (lines 129-166) issues one `findChunkByIndex` query per neighbour; harness: 3 hits → 5 extra round trips. `findChunkByIndex` swallows all exceptions (ChunkRetrievalService.java:99-102).
- **Reproduction:** Harness `basicVsEnhancedContext` (findChunkByIndexCalls).
- **Impact:** Latency grows linearly with top-K; DB errors during enrichment are silently ignored.
- **Recommended remediation:** Single batched query `WHERE (document_id, chunk_index) IN (...)` or window query; propagate DB errors.
- **Proposed milestone:** M1.3
- **Acceptance criteria:** Enrichment uses exactly one query per request (verified by spy/statement count); DB errors propagate as DATABASE_UNAVAILABLE.

### PERF-003

**'Streaming' readers materialize whole documents for DOCX/XLSX; PDFBox loads full PDF**

- **Severity:** Medium
- **Component:** document-streaming-ingestion-service/src/main/java/com/learning/rag/processor/StreamingDocumentProcessor.java
- **Verification status:** VERIFIED_STATIC
- **Evidence:** `DocxStreamReader` wraps `extractor.getText()` in a StringReader (line 144); `XlsxStreamReader` builds the full text (lines 169-210) using the DOM `XSSFWorkbook`; `Loader.loadPDF(file)` (line 63). README acknowledges partially.
- **Reproduction:** Static; measure heap with a large XLSX.
- **Impact:** Large spreadsheets/documents can exhaust heap despite streaming chunking.
- **Recommended remediation:** SAX-based XLSX (`XSSFReader`), per-paragraph DOCX iteration, PDF memory settings (`MemoryUsageSetting`); size limits.
- **Proposed milestone:** M6.3
- **Acceptance criteria:** Peak heap below a documented bound for a 100k-row XLSX benchmark.

### PERF-004

**Blocking LLM calls without timeouts or circuit breaking; no streaming to clients**

- **Severity:** Medium
- **Component:** demorag/src/main/java/com/rag/learning/demorag/service/*RagService.java
- **Verification status:** VERIFIED_STATIC
- **Evidence:** `chatModel.stream(prompt)...reduce(...).block()` (RagService.java:85-88; EnhancedRagService.java:261-264) without timeout; request thread blocked for the full generation; no resilience4j.
- **Reproduction:** Static.
- **Impact:** Thread exhaustion under slow provider responses; no time-to-first-token for users.
- **Recommended remediation:** Timeouts and circuit breaker in M1.3 (classified TIMEOUT error); SSE streaming endpoint in M3.
- **Proposed milestone:** M1.3
- **Acceptance criteria:** Provider call exceeding the configured timeout returns TIMEOUT error within timeout + 1 s (test with stubbed slow model).

### SEC-003

**User queries and document content logged by default**

- **Severity:** Medium
- **Component:** demorag, document-streaming-ingestion-service
- **Verification status:** VERIFIED_STATIC
- **Evidence:** `log.info("Query: {}", query)` (RagService.java:50, EnhancedRagService.java:55, RagController.java:38/76/124); DEBUG logging enabled by default for RagService/EnhancedRagService/vectorstore/jdbc (`demorag/src/main/resources/application.properties:80-86`); Gemini error bodies logged (EmbeddingService.java:106); `spring.jpa.show-sql=true` in ingestion.
- **Reproduction:** Static.
- **Impact:** Sensitive questions and document fragments persist in logs.
- **Recommended remediation:** Structured logging with redaction; log query hashes/lengths by default; DEBUG off by default.
- **Proposed milestone:** M1.4
- **Acceptance criteria:** Default profile logs contain no raw query or chunk text (log-capture test).

### SEC-005

**Untrusted file ingestion without size, type or decompression safeguards**

- **Severity:** Medium
- **Component:** document-streaming-ingestion-service
- **Verification status:** VERIFIED_STATIC
- **Evidence:** Type determined by extension only (`DocumentIngestionRoute.java:105-110`); no size/page limits; POI/PDFBox parse untrusted input in-process; no MIME sniffing or malware scanning.
- **Reproduction:** Static.
- **Impact:** Denial of service (zip bombs, huge files), parser exploits.
- **Recommended remediation:** Size/page/ratio limits, Apache Tika MIME detection, isolated parser worker in later milestones.
- **Proposed milestone:** M1.4
- **Acceptance criteria:** Files over the configured size or decompression ratio are rejected with reason; tests with crafted inputs.

### SEC-006

**Secret and configuration hygiene: default DB credentials, DB port on all interfaces, API key in URL, .env loaded by tests**

- **Severity:** Medium
- **Component:** compose, application.properties, EmbeddingService
- **Verification status:** VERIFIED_STATIC
- **Evidence:** `docker-compose.yaml` hard-codes `rag_password` and publishes `5432:5432` on all interfaces; property defaults `${DB_PASSWORD:rag_password}`; API key passed as `?key=` query parameter (both EmbeddingService.java:95); spring-dotenv loads `.env` from the working directory, so `mvn test` reads the real key (the assessment overrode it); `.claude/settings.json` pre-approves `git commit`, `git add *` and `git rm *`.
- **Reproduction:** Static.
- **Impact:** Credential reuse, key leakage via URLs/proxies/logs, accidental paid calls from tests, agent tooling can commit without review.
- **Recommended remediation:** Required (no default) secrets outside dev; bind DB to 127.0.0.1; `x-goog-api-key` header; tests use a `test` profile that never loads `.env`; review agent permission allow-list.
- **Proposed milestone:** M1.4
- **Acceptance criteria:** Tests pass with no `.env` present and make zero outbound provider calls (network-deny test); compose binds 127.0.0.1.
- **Reconciliation (M0 baseline step 1, 2026-12-09):** Split (primary milestone unchanged, M1.4): SEC-006a in M1.1 (tests never load `.env`; compose binds 127.0.0.1; no default DB password, including the `.env.example` placeholder from baseline PR #9); SEC-006b in M1.4 (API key in `x-goog-api-key` header; agent permission allow-list review).

### SEC-007

**Public-repository content exposure: third-party PDFs and absolute local paths in stored metadata**

- **Severity:** Medium
- **Component:** document-streaming-ingestion-service/knowledgebase, StreamingIngestionService
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** Tracked `knowledgebase/ApacheSparkCheatSheet.pdf`, `KafkaCheatSheet.pdf` (and untracked CoreJava/HTML5/Python/Reactjs cheat sheets) appear to be third-party publications (licensing not verified). `originalPath` metadata stores the absolute path, including the OS user directory (harness document_master.metadata).
- **Reproduction:** Harness `ingestSyntheticMarkdown` → inspect metadata.
- **Impact:** Possible copyright issue in a public repo; leakage of local environment details into the DB and any API that returns metadata.
- **Recommended remediation:** Owner decision on third-party files (remove, replace with synthetic or licensed content); store relative/logical source URIs.
- **Proposed milestone:** M1.4
- **Acceptance criteria:** Repository contains only content with documented licence; stored source URIs are relative/logical.

### SEC-008

**Prompt-injection exposure (direct and indirect)**

- **Severity:** Medium
- **Component:** demorag/rag/system-prompt-template.st, *RagService
- **Verification status:** VERIFIED_STATIC
- **Evidence:** Retrieved document text is concatenated into the system message without delimiting or instruction hierarchy (RagService.java:77-80); no-evidence path embeds the raw query in an instruction (DEF-014); no injection test cases in the dataset.
- **Reproduction:** Static; adversarial cases to be added in M5.
- **Impact:** Documents or queries can override grounding rules or exfiltrate context.
- **Recommended remediation:** Context in a delimited user/tool block, instruction hierarchy, output constraints; adversarial evaluation suite (M4/M5) and security regression gate (M16).
- **Proposed milestone:** M3.1
- **Acceptance criteria:** Prompt-injection suite (≥ 30 cases) attack success rate below the approved threshold; gate in CI from M4.
- **Reconciliation (M0 baseline step 1, 2026-12-09):** Milestone M3 → M3.1. Umbrella M3 is split; allocated to M3.1.

### SEC-009

**Raw exception and provider messages returned to clients**

- **Severity:** Medium
- **Component:** demorag/src/main/java/com/rag/learning/demorag/controller/RagController.java
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** Harness: generation failure → HTTP 500 body `{error, message: 'simulated generation provider failure: 429 quota'}` (RagController.java:54-61 etc.).
- **Reproduction:** Harness `httpContracts`.
- **Impact:** Internal details and provider responses leak to callers.
- **Recommended remediation:** RFC 7807 problem details with stable error codes and correlation id; details only in logs.
- **Proposed milestone:** M1.3
- **Acceptance criteria:** Error bodies contain only documented fields (contract test).

### TEST-001

**Angular unit tests fail (2/2)**

- **Severity:** Medium
- **Component:** chat-ui
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `ng test --watch=false --browsers=ChromeHeadless`: `NG0201: No provider found for _HttpClient`; title assertion expects 'Hello, chat-ui' but template renders 'Chat Interface' (`chat-ui/src/app/app.spec.ts:21`). Evidence: `docs/milestones/M0/evidence/logs/ng-test.log`.
- **Reproduction:** As above in a scratch copy.
- **Impact:** No working frontend regression safety net.
- **Recommended remediation:** Provide HttpClient testing providers; update assertions; add service tests with HttpTestingController.
- **Proposed milestone:** M1.4
- **Acceptance criteria:** `ng test` passes headless in CI.
- **Reconciliation (M0 baseline step 1, 2026-12-09):** Severity reclassified High → Medium (approved via HD-15; M0.1 §5.3): two test-setup failures (missing HttpClient testing provider, stale title assertion), no product defect. Original M0 severity: High.

### TEST-003

**Context-load tests are environment-dependent and start the real file poller**

- **Severity:** Medium
- **Component:** document-streaming-ingestion-service, demorag
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** `DocumentIngestionServiceApplicationTests` starts Camel polling the configured `./input` folder (log: `Started document-file-polling`); with a DB and `.env` present this can ingest local files and call the provider. Both contextLoads tests pass with no database, so they do not verify DB wiring.
- **Reproduction:** `mvn test` in the module (assessment redirected input to an empty scratch folder).
- **Impact:** Unsafe test side effects; false confidence.
- **Recommended remediation:** `test` profile disabling routes/polling; Testcontainers for DB-backed slices.
- **Proposed milestone:** M1.1
- **Acceptance criteria:** Tests never read the real input folder or `.env`; DB-dependent tests use Testcontainers.
- **Reconciliation (M0 baseline step 1, 2026-12-09):** Milestone M1.4 → M1.1. Security and test-isolation correction moved to M1.1 (M-1): today `mvn test` in the real working tree loads the real `.env` and starts the Camel poller on the real `input/` folder (reconfirmed 2026-12-09: the ingestion context test creates `input/` in the build directory). Owns test isolation; SEC-006 keeps compose, header and default-credential items.

### TEST-005

**Evaluation assets exist but nothing executes them; documented schema differs**

- **Severity:** Medium
- **Component:** synthetic-data/evaluation
- **Verification status:** VERIFIED_STATIC
- **Evidence:** 12 questions (9 answerable, 3 out-of-scope) and `eval-config.json`; no runner. README example uses `expected_source` vs actual `expected_sources`; README sample questions reference Spark/Kafka PDFs, not the synthetic corpus.
- **Reproduction:** Static.
- **Impact:** No measurable baseline; claims about quality are unverified.
- **Recommended remediation:** M3: deterministic baseline runner (retrieval metrics + abstention); M4: full framework.
- **Proposed milestone:** M3.1
- **Acceptance criteria:** Runner produces a versioned report for both strategies on the synthetic set with zero provider calls in retrieval-only mode.
- **Reconciliation (M0 baseline step 1, 2026-12-09):** Milestone M3 → M3.1. Umbrella M3 is split; allocated to M3.1, which produces the reproducible retrieval and generation baseline measurements (M3). The general-purpose evaluation framework follows in M4.

### ARCH-002

**Dead code and conflicting dependencies**

- **Severity:** Low
- **Component:** all modules
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** Unused: `ChunkingService`, `IngestionService`, `DocumentProcessor` (non-streaming path), `DocumentChunkRepository.findSimilarChunks` (cosine `<=>`, inconsistent), `RagController.javaold`, `google-cloud-aiplatform` (unused, heavy). Resolved classpath contains both `poi-ooxml-lite 5.2.5` and `poi-ooxml-schemas 4.1.2` (duplicate classes). Evidence: `{EV}/logs/deps-*.txt`.
- **Reproduction:** `mvn dependency:list`.
- **Impact:** Confusion, larger attack surface, possible class conflicts.
- **Recommended remediation:** Remove unused code/dependencies after confirming with owner; keep ChunkingService only if retained as a benchmark strategy (M6).
- **Proposed milestone:** M1.4
- **Acceptance criteria:** No unused production classes per static analysis; duplicate-class check (enforcer banDuplicateClasses) passes.
- **Reconciliation (M0 post-merge verification, 2026-12-09):** New observation (post-merge, not a new finding ID; whether to register it separately is a human decision): with the resolved `commons-compress` 1.24.0 (direct pin `commons-compress.version` in the root `dependencyManagement`), POI 5.2.5 OOXML **writing** fails at runtime with `NoSuchMethodError: ZipArchiveOutputStream.putArchiveEntry(ZipArchiveEntry)` (observed while writing DOCX test fixtures for the DEF-012 fix; 8 test errors before the fixtures were switched to `java.util.zip`). Production code only reads DOCX/XLSX, and reading passed in all tests, so no production path is known to be affected. It shows that the pin is binary-incompatible with the POI version in use. Allocation unchanged: resolve with the POI/commons-compress alignment under SEC-004b (M1.4), and add a test that writes and re-reads an OOXML file with the resolved classpath.
- **Reconciliation (M0 closure record, 2026-12-09):** Owner decision: the POI 5.2.5 / `commons-compress` 1.24.0 OOXML writer incompatibility stays **under ARCH-002**. It is not a separate finding, so the register keeps 49 findings. Remediation in M1.4 alongside SEC-004b (POI/commons-compress alignment), with a test that writes and re-reads an OOXML file on the resolved classpath. Supersedes 'human decision' in the post-merge note.

### ARCH-005

**Single global corpus: no knowledge-base, collection or tenant model**

- **Severity:** Low
- **Component:** schema
- **Verification status:** VERIFIED_STATIC
- **Evidence:** `document_master` has no KB/tenant/owner columns; retrieval searches all chunks (ChunkRetrievalService.java:33-51).
- **Reproduction:** Static.
- **Impact:** Blocks access control and multi-KB features.
- **Recommended remediation:** Introduce KB and ownership model with migrations before exposing upload or multi-user features (M3.2/M6.1).
- **Proposed milestone:** M3.2
- **Acceptance criteria:** Every chunk belongs to exactly one KB; retrieval requires a KB scope.

### DEF-018

**System prompt renders a stray '$' before the context**

- **Severity:** Low
- **Component:** demorag/src/main/resources/rag/system-prompt-template.st
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** Template uses `${context}` while Spring AI's ST renderer uses `{}` delimiters; captured prompt: `--- CONTEXT --- $=== Source: ...`.
- **Reproduction:** Harness `basicVsEnhancedContext` (systemPromptHead).
- **Impact:** Cosmetic prompt defect; indicates the template is not tested.
- **Recommended remediation:** Use `{context}`; add a prompt-rendering unit test.
- **Proposed milestone:** M1.3
- **Acceptance criteria:** Rendered prompt snapshot test contains no unresolved/stray template characters.

### DEF-020

**UTF-8 BOMs in synthetic corpus and evaluation JSON/JSONL**

- **Severity:** Low
- **Component:** synthetic-data/
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** All 10 files under `synthetic-data/` start with EF BB BF. Python `json.loads` fails on `questions.jsonl` ('Unexpected UTF-8 BOM'); the BOM becomes the first character of the first chunk of every synthetic document (probe `bomInFirstChunk=true`). Evidence: `docs/milestones/M0/evidence/logs/m0-ingestion-harness.log`.
- **Reproduction:** `python -c "import json; json.loads(open('synthetic-data/evaluation/questions.jsonl').readline())"`.
- **Impact:** Evaluation tooling breaks; invisible characters pollute embeddings and exact-match checks.
- **Recommended remediation:** Strip BOMs; strip U+FEFF during text extraction; schema-validate datasets in CI.
- **Proposed milestone:** M1.2
- **Acceptance criteria:** No BOM in repository text files (CI check); extracted text never starts with U+FEFF.

### DEF-021

**Configuration knobs that are ignored or undefined**

- **Severity:** Low
- **Component:** demorag, document-streaming-ingestion-service
- **Verification status:** VERIFIED_STATIC
- **Evidence:** `chunking.*` (`demorag/src/main/resources/application.properties:71-73`) unused; chunk size/overlap are constants (`StreamingChunkingService.java:15-17`); `rag.retrieval.adjacent-chunk-count` and `enable-reranking` unused; `rag.retrieval.max-context-length` not defined (code default 8000); `file.monitor.*` unused; `embedding.batch-size` does not batch provider calls.
- **Reproduction:** Static (grep for property usage).
- **Impact:** Operators change settings with no effect; experiments become irreproducible.
- **Recommended remediation:** Typed `@ConfigurationProperties` with validation; remove dead keys; document every knob.
- **Proposed milestone:** M1.3
- **Acceptance criteria:** Every property in application config is bound and validated; startup fails on unknown `rag.*`/`chunking.*` keys.

### DOC-002

**No engineering standards or agent instructions in the repository**

- **Severity:** Low
- **Component:** repository
- **Verification status:** VERIFIED_STATIC
- **Evidence:** No CLAUDE.md, AGENTS.md, CONTRIBUTING, ADRs or coding standards; AIEngineeringStandards not found locally or referenced.
- **Reproduction:** Static.
- **Impact:** Inconsistent contributions; no decision record.
- **Recommended remediation:** M2: engineering standards, ADR process, definition of done, agent instructions.
- **Proposed milestone:** M2
- **Acceptance criteria:** Standards and ADR template merged; referenced from README.

### DOC-003

**Existing PlantUML diagrams partially stale**

- **Severity:** Low
- **Component:** puml/
- **Verification status:** VERIFIED_STATIC
- **Evidence:** e.g. `puml/demoragbackendservice/demoragbackendservice.puml` shows a `QueryService` component that does not exist; diagrams assume a working HNSW index. PlantUML not installed on the assessment host, so diagrams were not rendered.
- **Reproduction:** Static.
- **Impact:** Architecture documentation diverges from code.
- **Recommended remediation:** Keep existing diagrams; maintain authoritative C4 diagrams under docs/architecture/diagrams; render in CI.
- **Proposed milestone:** M2
- **Acceptance criteria:** Diagrams render in CI without errors; reviewed against code at each milestone.

### SEC-010

**CORS policy hard-coded to one dev origin and one endpoint**

- **Severity:** Low
- **Component:** demorag/src/main/java/com/rag/learning/demorag/config/WebConfig.java
- **Verification status:** VERIFIED_RUNTIME
- **Evidence:** Harness preflights: POST /ask from http://localhost:4200 → 200; GET /ask-enhanced from :4200 → 403; other origins → 403. `allowCredentials(true)` with wildcard headers.
- **Reproduction:** Harness `httpContracts` (cors lines).
- **Impact:** Safe default for dev but requires code changes per environment.
- **Recommended remediation:** Externalize allowed origins per profile.
- **Proposed milestone:** M1.4
- **Acceptance criteria:** Allowed origins configured per profile; preflight tests per profile.
