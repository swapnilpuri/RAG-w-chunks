# M1.2 and M1.3 (rest) — Batch 2B Execution Record

**Status:** implemented on `feature/batch-2b-m1.2-m1.3-correctness` as one consolidated **draft** pull request. The consolidated independent review of head `5f92067` returned `CORRECTIONS_REQUIRED_BEFORE_ACCEPTANCE` (REV-B2B-01..09). The corrections are on the same branch and pull request (section 7): `READY_FOR_FOCUSED_INDEPENDENT_REVERIFICATION`.

**Not accepted or closed.** M1.2 and M1.3 are not accepted or closed. The registers in `docs/assessment` and `docs/roadmap` are unchanged: statuses change only at the owner's gate, after independent review and the owner's manual merge. AC-M1.1-07 remains **OPEN**. AC-M1.3-08 was already satisfied by Batch 2A and was not reimplemented.

**Scope:** the owner's Batch 2B execution package (2026-12-10).
- **M1.2:** DEF-005..DEF-012, DEF-020, TEST-002; AC-M1.2-01..07.
- **Rest of M1.3:** DEF-013..DEF-019, DEF-021, PERF-002, PERF-004, SEC-009; AC-M1.3-01..07.

**Decisions applied:**
- HD-05: content identity.
- HD-06: errors and API.
- HD-16: synthetic and mocked provider verification only.
- The bounded M1.1 dependency exception (fresh, disposable, synthetic databases only).

**Baseline:**
- `main` `a5227aa2a688f6eb954e6c189532d06259f555e9`, the merge of PR #14.
- Its tree `d6495d8055c1a9c49f07963ec5a5264ae76c9469` is identical to the tree of the PR #14 head `8383f6de8cb307f3f063bf034e20d433f10659e5`.

> **HD-16 notice.** Every result in this record comes from synthetic inputs, mocked chat models and fake or stubbed embedding providers. Nothing here is evidence of live provider behaviour, answer quality or production performance. No real or paid AI call was made.

## 1. Checkpoints

| Checkpoint | Commit | Content |
|---|---|---|
| CP-2B-01 | — | Baseline verified: `main` SHA, the PR #14 head and tree identity, toolchain pins, protected-resource boundary. |
| CP-2B-02 | `e0acc5b` | Additive V3 migration: content hash, `PENDING`/`READY` status, `ingestion_job`, UNIQUE(filename) dropped. Schema contract, conformance and runtime verification, logical checksum, recover-v2 filter, manual V3 rollback, unit-norm validation. |
| CP-2B-03 | `a6fea91` | Ingestion rework: canonical text and SHA-256 identity, staged documents, embedding outside transactions, exact-overlap chunking, failure classes and job records, startup recovery, single-move Camel route, XLSX/PDF handle release, BOM strip. |
| CP-2B-04/05 | `634492e` | One RAG pipeline for both strategies, with:<ul><li>HD-06 error taxonomy and RFC 7807 problem details, plus correlation id;</li><li>NO_EVIDENCE abstention;</li><li>deterministic context builder and one-statement adjacency;</li><li>prompt renderer with snapshot;</li><li>provider timeouts and circuit breaker;</li><li>typed and validated configuration, with unknown keys failing startup;</li><li>additive v1 API fields and OpenAPI;</li><li>minimal Angular change.</li></ul> |
| CP-2B-06 | — | Full verification (section 4). |
| CP-2B-07 | this commit | Documentation: this package, [SUPERSEDED_TEST_ASSERTIONS.md](SUPERSEDED_TEST_ASSERTIONS.md), [ADR-0002](../../architecture/decisions/ADR-0002-content-identity-and-staged-ingestion.md), [RECOVERY_RUNBOOK §6–7](../../database/RECOVERY_RUNBOOK.md#6-v3-ingestion-identity-and-job-records), the M1.3 status and the Batch 2A reconciliation. |

## 2. Behaviour after Batch 2B

### Ingestion (HD-05)
- **Identity.** A document is identified by the SHA-256 of its *canonical extracted text*: BOM and NUL removed, line endings normalised, whitespace runs capped, text trimmed.
  - Identical content is a duplicate whatever its filename. The job is recorded as `SKIPPED_DUPLICATE` with **0 provider calls**.
  - Changed content under a reused filename is a **separate document**: no overwrite and no rejection.
  - Documents ingested before V3 keep a `NULL` hash, take no part in duplicate detection, and are never backfilled. Versioning is deferred to M6.1.
- **Transactions.**
  - Every database write is a short `REQUIRES_NEW` transaction on a separate bean, so there is no self-invocation.
  - Embedding runs with **no transaction active**; a guard throws if one is.
  - A document is inserted as `PENDING`, its chunks are written batch by batch, and only then is it published `READY` in one statement. Retrieval reads only `READY` documents.
  - On failure, the staged document and its chunks are deleted. The job is then marked `FAILED` with a class, a retryability flag and a sanitised message.
  - A retry is a new job with `attempt = previous FAILED attempts + 1`. It is idempotent: no rows are left over from the failed run.
- **Startup recovery** (`rag.ingestion.recover-on-startup`, default `true`). This deletes `PENDING` documents and marks `RUNNING` jobs `FAILED`/`INTERRUPTED` (retryable). It assumes a **single ingestion instance** (ADR-0002).
- **Failure classes:** `NO_EXTRACTABLE_TEXT` (empty, whitespace-only, image-only), `UNSUPPORTED_FILE_TYPE`, `EXTRACTION_FAILED`, `EMBEDDING_FAILURE`, `EMBEDDING_INVALID`, `DATABASE_FAILURE`, `DUPLICATE_IN_PROGRESS`, `INTERRUPTED`, `INTERNAL_ERROR`.
- **Chunking.**
  - Exact overlap: chunk *n+1* starts exactly `overlap` characters before chunk *n* ends, or at a boundary chosen within the lookback.
  - Nothing is lost, and the chunks reconstruct the canonical text exactly.
  - There is no overlap-only trailing chunk, surrogate pairs are never split, and output is deterministic.
  - Chunking is streaming, with a bounded buffer.
- **Camel route.** Each input file ends as **exactly one** file:
  - in `archive/` on success, or `failure/` otherwise;
  - with a unique `name-N.ext` when the target already exists;
  - with no `input/inprogress/.camel` copies.

  `moveFailed` is a last-resort safety net that writes to `failure/` with an `.unhandled-<timestamp>` name.

### Query path (HD-06)
- **Shared pipeline.** One `RagPipeline` serves `basic-v1` (matches only) and `enhanced-v1` (matches plus adjacent chunks). It runs:
  1. validate;
  2. embed the query (with a timeout, and the unit norm checked);
  3. retrieve evidence in one `REPEATABLE READ` snapshot;
  4. build the context;
  5. generate (with a timeout).
- **Abstention.** No match above the threshold returns `status = NO_EVIDENCE` with a fixed response, HTTP 200 and **0 chat calls**.
- **Errors.** Every failure maps to one HD-06 code, returned as `application/problem+json` (RFC 7807) with `errorCode` and `correlationId`. Exception messages are never returned. Validation failures make no downstream call, and errors make 0 chat calls.

  | Code | HTTP |
  |---|---|
  | `INVALID_REQUEST` | 400 |
  | `INVALID_CONFIGURATION` | 500 |
  | `EMBEDDING_FAILURE` | 502 |
  | `RETRIEVAL_FAILURE` | 503 |
  | `DATABASE_UNAVAILABLE` | 503 |
  | `PROVIDER_TIMEOUT` | 504 |
  | `PROVIDER_UNAVAILABLE` | 503 |
  | `INTERNAL_ERROR` | 500 |

- **Context builder.**
  - Matches come first, in rank order. Adjacent chunks follow, ordered by their document's rank and then chunk index, and are admitted only when no match was left out.
  - The token budget is `rag.prompt.max-context-tokens`, estimated as `ceil(chars/4)`. A first match that does not fit is truncated in a surrogate-safe way and marked ` [...]`.
  - Adjacent chunks come from **one** bounded SQL statement (`unnest` of document ids and indexes, `READY` only), whatever the number of matches.
- **Prompt.** `rag/system-prompt.txt` has exactly one `{context}` placeholder. It is rendered literally, with no template engine and no stray `$`, and the system prompt is byte-identical to a reviewed snapshot.
- **API** (`/api/rag/v1`, [OpenAPI](../../api/rag-v1.openapi.yaml)).
  - Routes and the original fields are unchanged: `query`, `response`, `processingTimeMs`, `service`, and `features` on GET ask-enhanced.
  - Added fields: `status`, `strategyId`, `correlationId`, `sources`; `errorCode` appears on errors.
  - A missing or blank query returns 400. Queries longer than 4000 characters are rejected.
  - `X-Correlation-Id` is accepted (`[A-Za-z0-9._-]{1,64}`) or generated.
- **Angular.** The chat UI shows a no-evidence answer differently from an error, and shows the error code and reference id. There was no redesign.

## 3. Configuration (DEF-021)

Every `rag.*` and `chunking.*` key is bound to a typed, validated properties class. **An unknown or retired key under these prefixes fails startup**, with the key named.

Since REV-B2B-06 the check covers every supported source:
- application property files;
- command-line arguments;
- JVM system properties (except the reserved test-harness namespace `rag.it.*`);
- `SPRING_APPLICATION_JSON`;
- environment variables in the service's own namespaces (the OS environment and the `.env` source): `RAG_DATABASE_*`, `RAG_RETRIEVAL_*`, `RAG_PROMPT_*` and `RAG_PROVIDER_*` for demorag, and `RAG_DATABASE_*`, `RAG_INGESTION_*` and `CHUNKING_*` for ingestion.

Unrelated variables are never rejected. Examples: `PATH`, `RAG_DB_URL`, `RAG_IT_*`, the role passwords, and the other service's namespace.

Relaxed binding works as in Spring Boot:
- dotted keys match ignoring case, `-` and `_`;
- an environment variable matches its key in upper case with dots and dashes removed, ignoring `_`. For example, `RAG_RETRIEVAL_TOPK` and the legacy `RAG_RETRIEVAL_TOP_K` both bind `rag.retrieval.top-k`.

| Key | Default | Validation |
|---|---|---|
| `rag.retrieval.top-k` | 5 | ≥ 1 |
| `rag.retrieval.candidates` | 40 | ≥ top-k, ≤ 1000 |
| `rag.retrieval.ef-search` | 100 | ≥ candidates, ≤ 1000 |
| `rag.retrieval.similarity-threshold` | 0.3 | finite, -1–1 (**uncalibrated**, DEF-017) |
| `rag.retrieval.mode` | ANN | ANN / EXACT |
| `rag.retrieval.fallback-to-exact` | true | — |
| `rag.retrieval.fetch-adjacent-chunks` | true | enhanced strategy only |
| `rag.retrieval.adjacent-chunk-count` | 1 | 0–5 |
| `rag.prompt.max-context-tokens` | 2000 | ≥ 64 |
| `rag.prompt.max-prompt-tokens` | 8192 | 256–2,000,000; end-to-end budget: instructions + query + evidence + answer allocation (REV-B2B-04) |
| `rag.prompt.answer-tokens` | 1024 | ≥ 1, < max-prompt-tokens; a budget reservation, not sent to the provider |
| `rag.provider.generation-timeout` | 60s | 100ms–10m |
| `rag.provider.query-embedding-timeout` | 30s | 100ms–10m |
| `rag.provider.failure-threshold` | 5 | ≥ 1 consecutive failures to open the circuit |
| `rag.provider.open-duration` | 30s | 100ms–10m; then one trial call |
| `rag.provider.max-concurrent-calls` | 16 | 1–1000 outstanding provider operations (REV-B2B-05) |
| `rag.ingestion.recover-on-startup` | true | false skips recovery only; ownership is always enforced (REV-B2B-03-R1) |
| `rag.ingestion.instance-lock.heartbeat-interval` | 5s | > 0 |
| `rag.ingestion.instance-lock.transaction-timeout` | 60s | 1ms–24.8 days; `statement_timeout` and `idle_in_transaction_session_timeout` of the ownership session (REV-B2B-03-R1) |
| `chunking.chunk-size` / `chunk-overlap` / `buffer-size` / `boundary-lookback` | 1000 / 200 / 8192 / 100 | size 16–100,000; overlap ≤ size/2; buffer 256–1,048,576; size − lookback > overlap and > the canonical whitespace-run cap |

Retired, and now rejected at startup:
- `rag.retrieval.enable-reranking` (the exact rerank is always on);
- `rag.retrieval.max-context-length` (replaced by the token budget);
- the unused demorag `chunking.*` keys;
- `file.monitor.*`.
- `rag.ingestion.instance-lock.enabled`, any value (REV-B2B-03-R1: ingestion ownership cannot be disabled).

## 4. Verification (CP-2B-06, local, synthetic)

| Check | Result | Baseline |
|---|---|---|
| Root reactor `clean verify`, offline, `--network none`, JDK 21 container | 218 unit tests, 0 failures, 0 skipped: database-migrations 26, demorag 102, ingestion 90 | 149 |
| `check-test-evidence.py` (unit) | all modules, zero skipped; egress guard 11 denied lookups, all from deliberate probes | 11 |
| Disposable DB lane (`run-db-integration-tests.sh`) | 78 ITs, 0 failures, 0 skipped: database-migrations 43, demorag 22, ingestion 13 | 60 |
| `check-test-evidence.py --db-it` with the CI suite lists (now including `IngestionIdentitySchemaIT`, `EvidenceAssemblyIT`) | pass; fixture reachable 1, direct-IP blocked 8/8, DNS blocked 2/2 | 8 + 2 |
| Compose smoke test (disposable project) | 16/16 | 16 |
| BOM check / configuration hardening | 0 violations, allow-list now **empty**; 0 violations | — |
| JaCoCo line coverage, unit tests only (one-off CLI measurement, no build change) | 47.1% overall (1366/2899): demorag 69.4%, ingestion 72.0%, database-migrations 17.5% (that module is exercised mainly by the DB lane, which was not instrumented) | not previously reported |

The CI-only checks are evidenced only by the CI run at the exact PR head:
- provider-host blackhole self-tests: 12 emulated and 4 real-glibc;
- JDK 25 Enforcer rejection.

### Evidence (synthetic, HD-16)
- **50 MB heap bound (AC-M1.2-07)**, `HeapBoundedIngestionTest`. A forked JVM (`-Xmx32m -XX:+UseSerialGC`, Java 21.0.10) ingests a 52,428,893-byte synthetic text file through the real pipeline, with a fake embedder and an in-memory store. Result:
  - `status=SUCCEEDED chunks=72772 storedChunks=72772 embedCalls=72772`;
  - `maxHeapBytes=32440320`;
  - `sampledPeakHeapBytes=24789216`;
  - `heapPoolPeakSumBytes=25929592`.

  The negative control holds the same file as one string and fails with `OutOfMemoryError` (exit 1), which shows the bound is meaningful.
- **Chunking fuzz (AC-M1.2-01/02)**, `StreamingChunkingPropertyTest`, seed `187919376422`: 10,000 random Unicode cases (7,268 multi-chunk; 29,839 chunks; 1,853,529 characters). Each case is checked for:
  - exact overlap;
  - exact reconstruction;
  - no overlap-only trailing chunk;
  - surrogate safety;
  - determinism;
  - size bounds.

## 5. Traceability

### Findings (21)

| Finding | Implementation | Evidence (tests) |
|---|---|---|
| DEF-005 overlap dropped | `StreamingChunkingService` exact overlap | `StreamingChunkingPropertyTest`, `ChunkingServiceTest.chunkText_consecutiveChunksOverlap` |
| DEF-006 overlap-only trailing chunk | chunk loop ends at text end | `StreamingChunkingPropertyTest.inputsAtAndAroundTheSizeLimitHaveNoOverlapOnlyTrailingChunk` |
| DEF-007 char boundaries / surrogates / len÷4 | surrogate-safe cuts; one shared `ceil(chars/4)` heuristic (limitation L2) | `StreamingChunkingPropertyTest.whitespaceFreeText…`, `CanonicalTextTest.replacesUnpairedSurrogatesAndKeepsPairs` |
| DEF-008 self-invocation / long transaction | `JdbcIngestionStore` short `REQUIRES_NEW` writes; embedding with no transaction | `IngestionDatabaseIT.noProviderCallRunsInsideATransactionAndAStagedDocumentIsNeverReady` |
| DEF-009 empty documents recorded as successful | `NO_EXTRACTABLE_TEXT`; V3 `document_master_ready_has_chunks` | `IngestionPipelineTest.emptyAndWhitespaceOnly…`, `…imageOnlyPdfAndEmptyDocxAndXlsx…`, `IngestionDatabaseIT.aFileWithoutExtractableText…` |
| DEF-010 filename identity | SHA-256 content hash, unique partial index | `IngestionDatabaseIT.identicalContentIsSkipped…`, `…changedContentUnderAReusedFilename…`, `…concurrentIdenticalIngestions…`, `IngestionIdentitySchemaIT` |
| DEF-011 `.camel` copies | single move via the `RagFinalPath` header | `CamelRouteCompatibilityTest` (3) |
| DEF-012 no job records / retry | `ingestion_job`, failure classes, attempts, recovery | `IngestionDatabaseIT.aFailedRunLeavesNoRows…`, `…recoveryRemovesInterruptedStaging…`, `IngestionPipelineTest` |
| DEF-020 BOMs | `CanonicalText` strips U+FEFF; synthetic-data BOMs removed; allow-list emptied | `CanonicalTextTest.removesBomAndNul…`, the CI BOM check |
| TEST-002 tautological test | reconstruction assertion; property tests | `ChunkingServiceTest`, `StreamingChunkingPropertyTest` |
| DEF-013 error masking | HD-06 taxonomy, `RagPipelineException`, `RagExceptionHandler` | `RagPipelineTest.everyTechnicalFailureIsClassified…`, `RagApiContractTest.everyErrorCodeMaps…` |
| DEF-014 extra LLM call on no evidence / error | abstention and errors return before generation | `RagPipelineTest.noEvidence…`, `EvidenceAssemblyIT.noMatchAboveTheThreshold…`, `RetrievalCorrectnessIT.anInvalidQueryEmbedding…CallsNoModel` |
| DEF-015 adjacent chunks displace ranked ones | `ContextBuilder` | `ContextBuilderTest` (2,000 random cases), `EvidenceAssemblyIT.allTopKMatchesArePlacedInRankOrder…` |
| DEF-016 basic has no budget / non-deterministic | shared builder and budget for both strategies | `RagPipelineTest.basicUsesNoAdjacencyAndPromptsAreByteIdentical…`, `ContextBuilderTest` |
| DEF-017 unit-norm assumption; threshold | `EmbeddingVectors.requireUnitNorm` at write and query (tolerance 1e-3); threshold **not calibrated** (L1) | `EmbeddingUnitNormTest`, `IngestionPipelineTest.invalidVectorsAreRejected…`, `RetrievalCorrectnessIT` |
| DEF-018 stray `$` | literal `{context}` renderer | `PromptRendererTest` (4) |
| DEF-019 API gaps | typed DTOs, OpenAPI, sources, errorCode, 400 on a missing query | `RagApiContractTest` (13), `OpenApiDocumentTest` (2) |
| DEF-021 ignored configuration knobs | typed properties; `ConfigurationKeyGuard` in both services | `ConfigurationKeyGuardTest` (4 + 4) |
| PERF-002 N+1 adjacency | one `unnest` statement | `EvidenceAssemblyIT.adjacencyIsOneStatementWhateverTheNumberOfMatches` |
| PERF-004 timeouts and circuit breaker | `ProviderGateway` | `RagPipelineTest.aSlowModel…`, `…aSlowQueryEmbedding…WithinTheTimeoutPlusOneSecond`, `…consecutiveProviderFailuresOpenTheCircuit…` |
| SEC-009 raw exception messages | sanitised problem details plus correlation id; sanitised job messages | `RagApiContractTest.anUnexpectedFailureIsAnInternalErrorWithoutTheExceptionMessage`, `IngestionPipelineTest.aDatabaseFailureWhileWriting…` |

### Acceptance criteria (14)

| AC | Evidence |
|---|---|
| AC-M1.2-01 overlap property | `StreamingChunkingPropertyTest` (10,000-case fuzz) |
| AC-M1.2-02 reconstruction | `StreamingChunkingPropertyTest`, `ChunkingServiceTest` |
| AC-M1.2-03 empty / whitespace / image-only → FAILED | `IngestionPipelineTest` (2), `IngestionDatabaseIT.aFileWithoutExtractableText…` |
| AC-M1.2-04 hash duplicate, 0 provider calls | `IngestionPipelineTest.identicalContentUnderAnyFilename…`, `IngestionDatabaseIT.identicalContentIsSkipped…` |
| AC-M1.2-05 N inputs → N outputs | `CamelRouteCompatibilityTest.manyInputsGiveExactlyOneOutputEachAndNeverOverwrite` |
| AC-M1.2-06 failure class and idempotent retry | `IngestionDatabaseIT.aFailedRunLeavesNoRowsIsClassifiedRetryableAndItsRetryIsIdempotent` |
| AC-M1.2-07 50 MB heap-bounded | `HeapBoundedIngestionTest` (section 4) |
| AC-M1.3-01 eight error codes contract | `RagApiContractTest.everyErrorCodeMaps…`, `OpenApiDocumentTest`, `RagPipelineTest` |
| AC-M1.3-02 0 LLM calls on no evidence / error | `RagPipelineTest`, `EvidenceAssemblyIT`, `RetrievalCorrectnessIT` |
| AC-M1.3-03 harness: matches before adjacent | `EvidenceAssemblyIT.allTopKMatchesArePlacedInRankOrderBeforeAnyAdjacentChunk`, `ContextBuilderTest` |
| AC-M1.3-04 byte-identical prompts within budget | `PromptRendererTest`, `RagPipelineTest.basicUses…ByteIdentical…`, `ContextBuilderTest` |
| AC-M1.3-05 one DB query for enrichment | `EvidenceAssemblyIT.adjacencyIsOneStatement…` (statement count through a JDBC proxy) |
| AC-M1.3-06 v1 contract, no removed fields | `RagApiContractTest`, `OpenApiDocumentTest` |
| AC-M1.3-07 unit norm at write and query | `EmbeddingUnitNormTest`, `IngestionPipelineTest.invalidVectors…`, `RetrievalCorrectnessIT.anInvalidQueryEmbedding…` |

AC-M1.3-08 was satisfied by Batch 2A (SEC-004a); it was not touched.

## 6. Limitations and deviations

- **L1 — DEF-017 threshold.** The 0.3 similarity threshold is not calibrated. Calibration needs real embeddings and an evaluation set, which are out of scope under HD-16; it is deferred to the evaluation milestones.
- **L2 — DEF-007 token estimate.** `ceil(chars/4)` is a documented heuristic, not the model tokenizer. The budget can therefore be inexact for non-Latin text (M6.2). Boundaries are character, sentence and whitespace based. `BreakIterator` is not used.
- **L3 — Single ingestion instance.** ~~Assumed, not enforced.~~ **Enforced since REV-B2B-03** (section 7): a second instance fails closed. Several *active* ingestion instances (work sharing) remain unsupported and would need distributed orchestration, which is out of scope.
- **L4 — DEF-020 dataset schema validation.** ~~Not added.~~ **Added in REV-B2B-08** (section 7): JSON Schemas in `synthetic-data/schemas`, `scripts/ci/check-datasets.py` and negative fixtures, run in the Hygiene CI job.
- **L5 — Angular.** The chat-ui change was type-checked locally with `tsc` (app and spec configurations). Angular is not built or tested in CI.
- **L6 — Superseded assertions.** Assertions pinned in Batch 2A were deliberately superseded where HD-06 or DEF-011 require it. They are listed in [SUPERSEDED_TEST_ASSERTIONS.md](SUPERSEDED_TEST_ASSERTIONS.md). No test was skipped or weakened, and the totals grew from 149 to 218 unit tests and from 60 to 78 ITs.
- **L7 — Scope kept to the package.** Out of scope and not done:
  - Guava, Commons Compress and POI advisories (M1.4); DOCX/XLSX inputs remain trusted-source only (Batch 2A §2a–2b).
  - No dependency change, upload endpoint, streaming API, hybrid/BM25, OCR, new chunking strategy or provider, versioning, legacy access, backfill or re-embedding.
- **L8 — Protected legacy boundary.** The volume `document-streaming-ingestion-service_postgres_data` and the container `pgvector-db` were not inspected, mounted, connected to or changed. Only disposable, uniquely named resources created by this execution were used, and their ownership was checked before removal. V1, V1.1, V1.2 and V2 are unmodified; V3 is additive.

## 7. Consolidated independent review corrections (REV-B2B-01..09)

The review was of head `5f9206718e96a51a2de678ef8bb08f87425c1374` (base `a5227aa`). Its disposition was `CORRECTIONS_REQUIRED_BEFORE_ACCEPTANCE`. All nine findings are resolved on this branch.

Scope was kept to the package:
- no new dependency;
- no migration change (V1–V3 are byte-identical to the reviewed head; no new failure class needs a schema change);
- no register change;
- no change to workflow permissions, action pins, branch protection or job (status-check) names.

| Finding | Change | Regression evidence |
|---|---|---|
| **REV-B2B-01** atomic publication (High) | `IngestionStore.publishAndComplete` publishes the document (`PENDING`→`READY`) and completes the job (`RUNNING`→`SUCCEEDED`) in one short transaction. Every transition validates its row count (document, job, chunk rows); `failJob`, `recordHash`, `completeAsDuplicate` and `insertChunks` refuse rows in the wrong state. An ambiguous commit is resolved from the job row. No provider call happens inside the transaction. | `IngestionOwnershipIT.publicationAndJobCompletionCommitInOneTransaction` (same `xmin`), `…aFailureWhileCompletingTheJobRollsBackThePublication`, `…transitionsValidateTheirRowCountsAndNeverPublishForATerminalJob`, `…aLostLockSessionFencesEveryWriteAndASuccessorRecoversSafely` (recovery after interruption and retry); `IngestionPipelineTest` failure before, during and after publication, `aCommittedPublicationWhoseCallFailedIsReportedAsSucceeded`, `publicationAndJobCompletionAreOneStepAndNoProviderCallHappensDuringIt`, retry idempotency |
| **REV-B2B-02** hash and content consistency (High) | Pass 2 streams the canonical text through `CanonicalText.DigestingReader` (constant memory). The pass-2 hash and length must equal pass 1 before publication; otherwise `CONTENT_CHANGED` (retryable): staging discarded, job `FAILED` with both digests in its message, nothing published. | `IngestionPipelineTest.contentThatChangesBetweenTheHashingAndTheChunkingPassIsNeverPublished` (one character changed, same length), `…aSecondPassThatIsShorterOrLongerIsAlsoDetected`, `…theSecondPassDigestEqualsTheFirstForEveryStableInput`; `CanonicalTextTest` digesting-reader tests; duplicates still use zero provider calls; `HeapBoundedIngestionTest` still bounded (below) |
| **REV-B2B-03** single instance enforced (High; write fencing and the configuration switch superseded by REV-B2B-03-R1, §8) | `IngestionInstanceLock`: a PostgreSQL session advisory lock on a dedicated connection, taken at startup before recovery. A second instance fails closed. Every progress write re-checks the lock in its transaction (`pg_locks`, by lock-session pid). A heartbeat detects a lost session, refuses writes (`OWNERSHIP_LOST`) and stops the file route. Release on shutdown happens after ownership ends. Recovery refuses to run without the lock. No schema object or dependency was added (ADR-0002 §8, RECOVERY_RUNBOOK §7). | `IngestionOwnershipIT` (first-instance ownership, second-instance rejection, active-ingestion preservation, release, lost session and safe recovery); `IngestionDatabaseIT.theRunningServiceOwnsTheSingleInstanceLockAndASecondInstanceFailsClosed` (a full second application instance) |
| **REV-B2B-04** end-to-end prompt budget (High) | `PromptAssembler` accounts for the instructions and delimiters of the template, the user query, the evidence (headers, separators, text) and `rag.prompt.answer-tokens` within `rag.prompt.max-prompt-tokens`. The evidence gets the remaining capacity (at most `max-context-tokens`) in unchanged priority order. A query leaving no room is `INVALID_REQUEST`; a budget that cannot hold the best evidence header is `INVALID_CONFIGURATION`. Both are decided before any model call. A configuration leaving no evidence room fails startup. The estimate is still `ceil(chars/4)`, not provider tokens. | `PromptAssemblerTest` (full-prompt reconstruction, long queries, empty remaining budget, oversized evidence, 1,500 random budgets), `RagPipelineTest` budget tests |
| **REV-B2B-05** provider resilience (High) | `ProviderGateway` is now an epoch-stamped CLOSED/OPEN/HALF_OPEN breaker. Stale completions are ignored, an interrupted trial frees the trial slot, and every terminal path resolves its permit exactly once. `rag.provider.max-concurrent-calls` (16) bounds outstanding operations: a slot is released only when the operation's thread ends. Timeouts cancel the operation. Shutdown rejects new calls and interrupts running ones. | `ProviderGatewayTest` (9 deterministic, latch-based tests); the existing `RagPipelineTest` timeout and breaker tests are unchanged |
| **REV-B2B-06** configuration sources (Medium) | Both `ConfigurationKeyGuard`s check files, the command line, system properties (except `rag.it.*`) and owned environment variables, with documented relaxed binding (section 3). | `ConfigurationKeyGuardTest` in both modules (positive and negative cases, misspelt and retired keys, unrelated variables) |
| **REV-B2B-07** feature flags (Medium) | The `features` values are derived from the effective configuration (`adjacentChunks` = fetch enabled and count > 0; `deduplication` acts on adjacent chunks only; `contextOptimization` is always applied). The field names, types and order are unchanged. | `RagControllerFeaturesTest`, `RagApiFeatureFlagsContractTest` (adjacency disabled), the unchanged `RagApiContractTest` |
| **REV-B2B-08** dataset schemas (Medium) | JSON Schemas in `synthetic-data/schemas`. `scripts/ci/check-datasets.py` (standard library; rejects unsupported schema keywords) adds strict JSON/UTF-8/BOM checks and the cross-record rules. 26 committed negative fixtures plus 2 generated ones. Two new steps in the existing Hygiene job. The dataset content and ids are unchanged. | `check-datasets.py --self-test` (28/28 rejected) and the validation of the real datasets |
| **REV-B2B-09** header overflow (Medium) | Every context path respects its character capacity, header and marker included. Filenames in headers are capped at 120 characters (code-point safe, control characters shown as spaces). When not even the header, one code point and the marker fit, the context is empty and flagged. | `ContextBuilderTest` (500-character filename at the 64-token minimum, Unicode cut, control characters, capacities −5..1200, zero capacity, worst-case header) |

### Verification of the corrected head (local, synthetic, JDK 21 container, offline)

| Check | Result | Before the corrections |
|---|---|---|
| Root reactor `clean verify`, `--network none` | **269** unit tests, 0 failures, 0 skipped: database-migrations 26, demorag 136, ingestion 107 | 218 (26/102/90) |
| `check-test-evidence.py` (unit) | pass; egress guard 11 denied lookups, all from deliberate probes | 11 |
| Disposable DB lane | **85** ITs, 0 failures, 0 skipped: database-migrations 43, demorag 22, ingestion 20 (`IngestionDatabaseIT` 14, `IngestionOwnershipIT` 6) | 78 (43/22/13) |
| `check-test-evidence.py --db-it`, with `IngestionOwnershipIT` added to the required suites | pass; fixture reachable 1, direct-IP blocked 8/8, DNS blocked 2/2 | — |
| Compose smoke test | 16/16 | 16 |
| BOM check, configuration hardening, dataset validation and self-test | 0 / 0 violations; datasets valid; 28/28 negative cases rejected | — |
| Bounded memory (`HeapBoundedIngestionTest`, `-Xmx32m`, 52,428,893-byte file) | `SUCCEEDED`, 72,772 chunks; sampled peak heap 24,801,152 bytes, with the pass-2 digest | 24,789,216 |
| Migrations | V1, V1.1, V1.2, V2 and V3 are byte-identical to the reviewed head | — |
| Registers | findings.json (49), milestones.json and acceptance_criteria.json are unchanged | — |

The accepted DOCX/XLSX, Unicode and chunk-reconstruction tests all pass unchanged. One assertion was superseded, as REV-B2B-06 requires ([SUPERSEDED_TEST_ASSERTIONS.md](SUPERSEDED_TEST_ASSERTIONS.md)).

### Limitations after the corrections
- Token counts remain the approved `ceil(chars/4)` estimate (L2, M6.2). `answer-tokens` is a budget reservation; it is not sent to the provider as an output limit.
- `ProviderGateway` cannot stop a provider client that ignores interruption. Such an operation keeps its slot until it ends. That is the bound, by design.
- The ownership lock enforces one owning instance per database. Active-active ingestion is not supported.
- L1, L5, L7 and L8 are unchanged.

## 8. Focused re-verification correction (REV-B2B-03-R1)

The focused independent re-verification of PR #15 at `e6498ec` accepted REV-B2B-01, 02 and 04..09 and left one residual finding: **REV-B2B-03-R1, ingestion ownership enforcement was not fully fail-closed.** Two gaps: (A) `rag.ingestion.instance-lock.enabled=false` with `rag.ingestion.recover-on-startup=false` let a normal runtime ingest without ownership; (B) writes ran on pool connections, so a `pg_locks` check at transaction start could not keep ownership valid up to commit, and a successor could acquire and recover while a stale owner's admitted transaction was still open. Only this finding was changed. Migrations, registers, workflows, branch protection and the other eight corrections are untouched.

### A. No configuration bypass
- The ownership bean (`IngestionConfig#ingestionInstanceLock`) is unconditional. It is acquired after the configuration-key guard and the schema check, and before recovery and the file route. If the lock is held elsewhere or the database is unreachable, startup fails.
- `rag.ingestion.instance-lock.enabled` is retired. Any value, including the `RAG_INGESTION_INSTANCE_LOCK_ENABLED` environment variable, fails startup as an unknown key. `recover-on-startup=false` skips recovery only.
- `JdbcIngestionStore` and `IngestionRecovery` cannot be constructed without an `IngestionOwnership`. `IngestionPipeline` checks ownership before the first write and before every embedding batch, so an instance without ownership neither writes nor calls the provider. The route, `StreamingIngestionService` and `IngestionService` all reach the pipeline.
- Hermetic test isolation: `@HermeticSpringBootTest` (via `@HermeticIngestionOwnership`) replaces the ownership bean definition with `RefusingIngestionOwnership`, which refuses every write. The test-only `BeanDefinitionRegistryPostProcessor` performing the replacement is neither a `@Component` nor a `@Configuration`, so applications started inside the test JVM never pick it up. Database ITs use `@SpringBootTest` + `@HermeticTestProperties` and the real lock.

### B. Ownership mechanism: the ownership session is the write session
- Every ingestion write runs on the connection that holds the session advisory lock (`IngestionOwnership.inOwnedTransaction`), one short transaction at a time. This covers progress writes, cleanup and recovery. Reads stay on the pool.
- **Safety argument.**
  - A successor acquires only after that session unlocked (orderly `close()`, which first waits for the in-flight transaction and ends ownership) or ended.
  - On session end, PostgreSQL aborts the open transaction before releasing the session's locks.
  - So every stale-owner transaction either committed before the successor acquired the lock, and is visible to its recovery (publication is atomic, REV-B2B-01), or never commits.
  - A stale owner has no other write connection.
  - The start-of-transaction `pg_locks` check remains as defence in depth only.
- **Bounds.** `statement_timeout` and `idle_in_transaction_session_timeout` on the ownership session (`rag.ingestion.instance-lock.transaction-timeout`, default 60s). A client stalled in a transaction loses the session and with it ownership. It cannot block a successor indefinitely.
- **Preserved.** Single instance; short transactions; provider calls outside transactions; atomic publication and completion; bounded memory; the least-privilege `rag_ingest` role (advisory locks need no privilege); idempotent retries; safe startup recovery. No new dependency, schema object or orchestration.
- **Trade-off.** Write transactions of the one instance are serialized on its ownership session. Interrupted work of a lost owner is cleaned up by the next owner's recovery, not by the lost owner.

### C. Deterministic regression evidence (disposable PostgreSQL 17)
`IngestionOwnershipIT` grew from 6 to 14 tests. Barriers hold the stale owner inside its open transaction. `pg_terminate_backend(pid, 30000)` returns only once the backend has exited. Waits are on latches or on database state, never on sleeps.

| Scenario | Test |
|---|---|
| A held after a chunk batch, before/after `READY`, after `SUCCEEDED`; A's session terminated; B acquires, recovers (1 document, 1 job) and stages work; A resumes: A's transaction never commits (`OWNERSHIP_LOST`), B's work is untouched, A cannot re-acquire, no orphans | `aStaleOwnerHeldInsideItsWriteTransactionNeverCommitsOnceASuccessorTookOverAndRecovered` ×4 |
| A's admitted recovery held before its `DELETE`; B takes over and stages work; A's recovery cannot delete it; a third instance and the former owner cannot recover | `aStaleOwnersAdmittedRecoveryCannotDeleteTheActiveWorkOfAValidSuccessor` |
| `close()` waits for the in-flight transaction; the lock stays held meanwhile; the successor sees the committed result and recovers nothing | `releaseWaitsForTheInFlightTransactionAndTheSuccessorSeesItsCommittedResult` |
| A client stalled in a transaction is ended by the 1 s idle bound; the successor takes over and recovers | `aStalledOwnerIsEndedByTheIdleInTransactionBoundAndCannotBlockOrOverlapASuccessor` |
| Real pipeline: at every provider call the ownership session is `idle` (no open transaction) | `theProviderIsNeverCalledWhileTheOwnershipSessionIsInATransaction` |

Runtime configuration, hermetic (no database): `IngestionOwnershipEnforcementTest` (6) and `HermeticIngestionOwnershipTest` (2).
- the retired switch fails startup, whatever its value;
- with recovery disabled, the production application still requires ownership, and with an unreachable database it fails before a file is consumed;
- the ownership bean carries no condition;
- the store refuses all ten write operations without ownership;
- the bypass is test-only;
- the service APIs and `direct:ingest-document` fail with `OWNERSHIP_LOST`, with no provider call and no connection.

Also covered:
- `ConfigurationKeyGuardTest`: the retired key, as a property and as an environment variable;
- `IngestionPipelineTest` (+2): no ownership means no write and no provider call, and loss during a run stops before the next batch;
- `IngestionDatabaseIT`: a second application instance fails closed with recovery enabled *and* disabled.

**Mutation check (local, not committed).** The old design was re-created inside the new API: the transaction ran on a separate connection, fenced only by the `pg_locks` check. Under it, `IngestionOwnershipIT` failed in 7 of 14 tests:
- the stale owner's admitted recovery committed after the successor took over and deleted the successor's active staging;
- a stalled stale transaction held the successor off indefinitely;
- in the publication races, the successor's recovery waited behind the stale transaction until the barrier timed out. Row-count validation kept that data consistent.
With the correction, all 14 pass.

### Verification of the corrected head (local, synthetic, JDK 21 container, offline)

| Check | Result | Before (`e6498ec`) |
|---|---|---|
| Root reactor `clean verify`, `--network none` | **279** unit tests, 0 failures, 0 skipped: database-migrations 26, demorag 136, ingestion 117 | 269 (26/136/107) |
| `check-test-evidence.py` (unit) | pass; egress guard 11 denied lookups, all deliberate probes | 11 |
| Disposable DB lane | **93** ITs, 0 failures, 0 skipped: database-migrations 43, demorag 22, ingestion 28 (`IngestionDatabaseIT` 14, `IngestionOwnershipIT` 14) | 85 (43/22/20) |
| `check-test-evidence.py --db-it` (CI's required suites) | pass; fixture reachable 1, direct-IP blocked 8/8, DNS blocked 2/2 | same |
| Compose smoke test | 16/16 | 16 |
| BOM, configuration hardening, dataset validation and self-test | 0 / 0 violations; datasets valid; 28/28 negative cases rejected | same |
| Bounded memory (`HeapBoundedIngestionTest`, `-Xmx32m`, 52,428,893-byte file) | `SUCCEEDED`, 72,772 chunks; sampled peak heap 24,837,808 bytes | 24,801,152 |
| Migrations, registers | V1–V3 byte-identical; findings.json (49), milestones.json, acceptance_criteria.json unchanged | — |

The test-count changes are additions only. No test was removed or weakened. `IngestionOwnershipIT`'s failure-injection test now injects through an intercepting ownership instead of a failing pool template; this is an equivalent restructuring.

### Limitations
- One owning instance per database; writes of that instance are serialized on its ownership session. Active-active ingestion remains out of scope.
- A lost owner does not clean up its own interrupted work; the next owner's startup recovery does (an operator restart is required after loss, as before).
- If the connection breaks during `COMMIT` itself, the outcome is still decided from the job row (REV-B2B-01); the race tests cover interruption before commit.
- The mutation check is local evidence and is not part of the committed suite.

