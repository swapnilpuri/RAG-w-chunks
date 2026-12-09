# M1 Corrective Implementation Plan

> **Status update (2026-12-09):** the M0 closure gates are complete ([M0_HUMAN_REVIEW.md §4.3](M0_HUMAN_REVIEW.md)). The owner approved the M1.1 detailed implementation plan, executed as packages M1.1-A to M1.1-D; package M1.1-A (build, security and test isolation) is implemented for independent review, see [docs/milestones/M1.1](../M1.1/README.md). Nothing beyond M1.1-A has been implemented. Finding allocations in this plan are unchanged.
>
> *Original status:* M0 deliverable. Plan **reconciled with the approved decisions** (HD-01, HD-02, HD-04, HD-07, HD-15 with modifications, ND-1..ND-3; [M0_HUMAN_REVIEW.md §4.1](M0_HUMAN_REVIEW.md)) in M0 baseline step 1, 2026-12-09. **M1 has not started and nothing here has been implemented.** M1.1 starts only on separate authorisation after the M0 closure gates ([M0_HUMAN_REVIEW.md §5](M0_HUMAN_REVIEW.md)). Changes are marked *Step 1*.

## 1. Goal

Turn the existing system into a **correct, reproducible, minimally safe baseline** without adding new RAG features, so that M2–M4 can measure it. M1 addresses 40 of the 49 findings; the other 9 are allocated to later milestones (§8).

## 2. Structure and order

| Sub-milestone | Theme | Depends on | Findings |
|---|---|---|---|
| **M1.1** | Build, database & environment | M0 acceptance; baseline PR #9 merged; HD-01, HD-02, HD-04, HD-07, ND-1, ND-3 | DEF-001, DEF-002, DEF-003, DEF-004, ARCH-001, TEST-003, SEC-002 (+ split parts SEC-006a, TEST-004a) |
| **M1.2** | Ingestion & chunking correctness | M1.1 | DEF-005, DEF-006, DEF-007, DEF-008, DEF-009, DEF-010, DEF-011, DEF-012, DEF-020, TEST-002 |
| **M1.3** | Retrieval, context & error handling | M1.1 (parallel with M1.2); HD-06, HD-08, HD-16 | DEF-013, DEF-014, DEF-015, DEF-016, DEF-017, DEF-018, DEF-019, DEF-021, PERF-002, PERF-004, SEC-009 (+ split part SEC-004a, **first**) |
| **M1.4** | Security, safety & baseline CI | M1.1, M1.2, M1.3; HD-03, HD-11a | DEF-022, SEC-001, SEC-003, SEC-004, SEC-005, SEC-006, SEC-007, SEC-010, TEST-001, TEST-004, ARCH-002, DOC-001 (+ mandatory ARCH-004a slice) |

*Step 1:* M1 still addresses 40 findings, each counted once at its primary milestone: M1.1 7, M1.2 10, M1.3 11, M1.4 12. Split findings (SEC-004, SEC-006, TEST-004) are counted in M1.4, where they close. DEF-001's corrective part was delivered by baseline PR #9; the finding is counted and closed once, in M1.1. *M0 version of this table:* M1.1 had 5 findings (no TEST-003/SEC-002) and gate HD-01/HD-02/HD-07; M1.4 had 14 (incl. SEC-002, TEST-003).

Each sub-milestone ends with a human review gate. Acceptance criteria IDs (AC-M1.x-nn) are in [MILESTONE_ACCEPTANCE_MATRIX.md](../../roadmap/MILESTONE_ACCEPTANCE_MATRIX.md).

## 3. M1.1 — Build, database & environment

### C1.1-a Remove BOMs from the two Java sources (DEF-001)
- **Scope / components:** ingestion `config/EmbeddingConfig.java`, `route/DocumentIngestionRoute.java`.
- **Approach:** Land the user's uncommitted changes as decided in HD-07, with the BOMs stripped as a separate first commit; add `.editorconfig` (`charset = utf-8`) and a CI check rejecting BOMs in `*.java`.
- ***Step 1 status:*** the corrective part is done in draft baseline PR #9 (ND-1: only the two leading BOMs removed; head `54813aa` verified BOM-free; isolated JDK 21 build passes 1 + 19 tests). *Post-merge:* PR #9 merged as `1d368d2` (BOM-free; isolated JDK 21 `clean verify` passes 1 + 29 tests; [M0_RECONCILIATION_REPORT.md §14](M0_RECONCILIATION_REPORT.md)). **M1.1 starts from `main` @ `1d368d2`**, plus the documentation-only merge if that lands first. M1.1 keeps only the **preventive** part: `.editorconfig`, explicit `project.build.sourceEncoding`, BOM check in the minimal CI (C1.1-h).
- **Alternatives:** `-encoding UTF-8` does not help — javac rejects `﻿` at column 1.
- **Preserve:** the uncommitted functional changes (TXT/MD support, DOCX fix, 3072 entity).
- **Tests / acceptance:** root build passes (AC-M1.1-01).
- **Rollback:** revert commit.

### C1.1-b Working vector index via migrations (DEF-002, ARCH-001)
- **Scope:** `init.sql`, `docker-compose.yaml`, new Flyway migrations (location per HD-04, proposed `rag-core` or the ingestion module first).
- **Approach (per HD-01 recommendation):** keep `embedding vector(3072)`; `V1__baseline.sql` = current tables without the failing index; `V2__halfvec_hnsw.sql` = `CREATE INDEX … USING hnsw ((embedding::halfvec(3072)) halfvec_ip_ops)`; pin `pgvector/pgvector:pg17` by tag or digest; retrieval SQL uses the same cast for candidates and re-ranks exactly on `vector`.
- **Alternatives:** exact search only; reduced dimensions with re-embedding; binary quantization — see [PROPOSED_TARGET_ARCHITECTURE.md §6](../../architecture/PROPOSED_TARGET_ARCHITECTURE.md#6-vector-index-strategy-c1).
- **Migration:** existing local DBs have the tables but no vector index → Flyway `baselineOnMigrate` at V1, then V2 applies. No re-embedding.
  - **M0.1 correction:** not true for the existing local volume (created with the 768-dim/IVFFlat `init.sql`, PostgreSQL 15, pgvector 0.5.1). It needs a conformance check, a same-major pgvector upgrade or a dump/restore, and an explicit one-time `baseline` instead of a standing `baselineOnMigrate`. Flyway Community has no undo, so rollback is a manual script. See [M0_RECONCILIATION_REPORT.md](M0_RECONCILIATION_REPORT.md) §3 and §6.
- ***Step 1 (HD-01, HD-04 approved):*** migrations live in a centralised, independently executable `database-migrations` module that is the only schema owner (services run Flyway *validate* only). The index uses `halfvec_cosine_ops` with `<=>` (not `halfvec_ip_ops`; unit norm unverified). Candidate count, final top-K and `hnsw.ef_search` are independently configurable (`SET LOCAL hnsw.ef_search` ≥ candidates). Candidates are reranked exactly on the full-precision `vector(3072)` column with cosine distance. The exact-search path stays as the reference and is benchmarked (recall@k vs exact on generated vectors at several settings; real-corpus recall in M1.3 under HD-16). `CREATE INDEX CONCURRENTLY` runs with `executeInTransaction=false`. Details: [M0_RECONCILIATION_REPORT.md §3.3–3.4](M0_RECONCILIATION_REPORT.md).
- **Rollback:** drop the index (V2 undo script documented); data unchanged. *(M0.1 correction: Flyway Community runs no undo scripts. Provide a manual `DROP INDEX CONCURRENTLY` script and a `flyway repair` procedure.)*
- **Risks:** RSK-01 (recall); planner not using the index if query form differs.
- **Tests / acceptance:** Testcontainers schema test (AC-M1.1-02), migration of a DB created with today's `init.sql` with equal row counts/checksums (AC-M1.1-03), EXPLAIN shows index use and recall@10 vs exact reported on the synthetic corpus (AC-M1.1-04).
- **Exclusions:** no new tables for KBs/versions (M6.1).

### C1.1-c Enforce the JDK (DEF-003)
- **Approach:** Maven enforcer `requireJavaVersion` per HD-02 (e.g. `[21,26)`), toolchains optional; README states the range; root `mvnw`.
- ***Step 1 (HD-02 approved):*** the range is **`[21,22)`**: Java 21 is the only supported build, test and runtime JDK. CI uses `setup-java` 21 and containers use Temurin 21. This is permanent enforcement in M1.1.
- **Acceptance:** AC-M1.1-01 including fail-fast on unsupported JDK.

### C1.1-d Single source of truth for embedding dimension (DEF-004)
- **Approach:** one property (`rag.embedding.dimensions`) read by both services; startup check that compares it with the DB column type (`format_type` from `pg_attribute`) and with the first provider response; entity column definition derived from migration, not hard-coded.
- **Acceptance:** dimension mismatch fails fast with a classified error (AC-M1.1-05).

### C1.1-e Database adoption and legacy schema assessment (ND-3, HD-04) — *Step 1, added*
- **Approach:** read-only assessment of the preserved legacy volume `document-streaming-ingestion-service_postgres_data` (schema, embedding dimension, extension and PostgreSQL versions, row counts), but only on an explicitly authorised **copy or backup**, never by attaching the live volume to a writable container. Conformance-check script for the known legacy variants V0a (768/IVFFlat) and V0b (3072, failed HNSW). Explicit one-time `flyway baseline` only after a passing conformance check and a restore-tested `pg_dump -Fc` backup.
- **Preserve:** all legacy data and embeddings. No re-embedding, migration, PostgreSQL major upgrade or deletion without separate approval.
- **Acceptance:** AC-M1.1-03 (fixture adoption without data loss), AC-M1.1-07 (read-only assessment + verified backup).

### C1.1-f Hermetic tests (TEST-003, SEC-006a) — *Step 1, moved from M1.4 (C1.4-j)*
- **Approach:** `test` profile that never loads `.env` and disables the Camel file poller; Testcontainers for DB tests; blocked provider egress; compose binds 127.0.0.1 with no default DB password (also replaces `DB_PASSWORD=rag_password` in `.env.example` with a placeholder).
- **Acceptance:** AC-M1.4-04 (ID kept, now in M1.1).

### C1.1-g Debug endpoints dev-only (SEC-002) — *Step 1, moved from M1.4 (C1.4-a)*
- **Approach:** `@Profile("dev")` on `DebugController`, which removes the unauthenticated write path that bypasses the single schema owner.
- **Acceptance:** AC-M1.4-01 (ID kept, now in M1.1).

### C1.1-h Minimal CI (TEST-004a) — *Step 1, added*
- **Approach:** a workflow running the root reactor build and tests on JDK 21 for every PR and branch, with a BOM check, no secrets and no provider egress. This replaces today's demorag-only check. The full matrix stays in M1.4 (C1.4-k). Stale PR #5 (a CI workflow rewrite with `contents: write`) should be closed or superseded by the human first.
- **Acceptance:** AC-M1.1-06.

## 4. M1.2 — Ingestion & chunking correctness

### C1.2-a Overlap fix + invariants (DEF-005, DEF-006, DEF-007)
- **Scope:** `StreamingChunkingService`; tests.
- **Approach:** carry the overlap tail across every emitted chunk (not only across buffer refills); never emit a chunk consisting only of overlap; boundary search that is code-point safe (no surrogate split) and has a hard-cut fallback for scripts without whitespace; make lookback configurable.
- **Invariants (property tests):** for consecutive chunks, `next.startsWith(tail(prev, overlap))` unless a boundary rule shortens it (documented); concatenation minus overlaps reconstructs the input; every chunk ≤ max size; no chunk ⊆ previous chunk.
- **Alternatives:** replace the streaming chunker with the in-memory one for files under a threshold (keeps two code paths — rejected).
- **Migration:** documents already ingested keep old chunks; re-ingestion is optional (HD-05 policy) — record `chunker_version` in chunk metadata.
- **Tests / acceptance:** AC-M1.2-01, AC-M1.2-02 (generated + synthetic corpora, CJK, whitespace-only, BOM).

### C1.2-b Real per-document transaction boundaries (DEF-008)
- **Approach:** decide intended semantics: all-or-nothing per document (today's actual behaviour, verified) is kept; remove the misleading self-invoked `REQUIRES_NEW`, make embedding calls happen outside the DB transaction (embed a batch, then write the batch), so the transaction is short.
- **Preserve:** all-or-nothing outcome (CAP-EX-013).
- **Acceptance:** mid-document failure leaves 0 chunk rows and status FAILED (existing harness scenario becomes a test).

### C1.2-c Empty documents are failures (DEF-009)
- **Approach:** 0 extracted characters (after trim) or 0 chunks → status FAILED with reason `EMPTY_CONTENT`, file to `failure/`.
- **Acceptance:** AC-M1.2-03.

### C1.2-d Content hash and duplicate policy (DEF-010)
- **Approach:** add `content_sha256` (migration V3) and compute it while streaming; duplicate detection by hash within the corpus; filename collision handled per HD-05 (recommended: same name + different hash = new version recorded but old one retained until M6.1 lifecycle exists; same hash = skip, 0 provider calls).
- **Acceptance:** AC-M1.2-04.
- **Exclusions:** full versioning UI and KB scoping (M6.1).

### C1.2-e File lifecycle and failure handling (DEF-011, DEF-012)
- **Approach:** configure Camel so `preMove` does not leave `.camel` copies (`move`/`moveFailed` relative to the in-progress folder, or `noop` + idempotent repository); record failure class (`EXTRACTION`, `EMPTY_CONTENT`, `DUPLICATE`, `PROVIDER`, `DB`, `UNSUPPORTED`) and message in `documents`; bounded retry for transient provider errors; a reprocess path (move from `failure/` back to `input/` is idempotent).
- ***Post-merge status:*** the DOCX part of the PR #9 parser-stream obligation is corrected (`a7b9475`, merged in `1d368d2`; 10 regression tests). **Still required here:** the same failure-path cleanup for `getXlsxReader`, with a corrupt-XLSX test that asserts the stream is closed. Native Windows verification that a corrupt DOCX/XLSX can be moved to `failure/` (file handle released). Build OOXML test fixtures with `java.util.zip` until the POI/commons-compress pin is aligned (ARCH-002 note, SEC-004b).
- **Acceptance:** AC-M1.2-05, AC-M1.2-06.

### C1.2-f BOM-free synthetic data (DEF-020)
- **Approach:** strip BOMs in `synthetic-data/` (content otherwise unchanged); readers strip a leading BOM defensively.
- **Acceptance:** first chunk of each synthetic doc has no `﻿` (part of AC-M1.2-02).

### C1.2-g Meaningful ingestion tests (TEST-002)
- **Approach:** replace the tautological overlap test; add property-based tests; Testcontainers ingestion integration test with a mocked provider (the M0 harness is the template); memory bound test for a 50 MB text file (AC-M1.2-07).

## 5. M1.3 — Retrieval, context & error handling

### C1.3-0 Spring Boot and Spring AI upgrade first (SEC-004a) — *Step 1, added*
- **Approach:** at the beginning of M1.3, before any other M1.3 change: Spring Boot to the latest 3.5.x patch and Spring AI from `1.1.0-M3` to GA, per HD-08 (still to be decided, before M1.3). If triage shows an advisory that is exploitable in this system (for example Tomcat or Spring MVC exposure, SEC-001), remediate it earlier as a separate, risk-based change.
- **Acceptance:** AC-M1.3-08 (upgrade merged first with the M1.1 regression suite green).
- **Note:** stale PR #5 contains no dependency upgrade. It only rewrites the CI workflow, so it does not help this item (see [M0_RECONCILIATION_REPORT.md §13](M0_RECONCILIATION_REPORT.md)).

### C1.3-a Separate failures from no-evidence (DEF-013, DEF-014, SEC-009)
- **Approach:** pipeline result `outcome ∈ {ANSWERED, ABSTAINED_NO_EVIDENCE, FAILED}`; exceptions are classified (embedding provider, DB, chat provider, timeout, validation, budget, …) and never swallowed; ABSTAINED returns a fixed abstention message **without** an LLM call (or a configurable single call that never embeds the raw query in instructions); FAILED → 503/502/504 with a stable error code and correlation id, no provider message.
- **Alternatives:** keep an LLM "general knowledge" fallback behind an explicit flag, labelled as ungrounded (HD-06).
- **Tests / acceptance:** AC-M1.3-01, AC-M1.3-02.

### C1.3-b One context builder for both strategies (DEF-015, DEF-016)
- **Approach:** shared `ContextBuilder`: rank-preserving admission of top-K hits first, then adjacent chunks only while budget remains; budget in tokens (estimated) with a configured maximum; deterministic ordering (rank, then document, then index); stable chunk ids for citations.
- **Acceptance:** AC-M1.3-03 (no top-K hit dropped in favour of a neighbour), AC-M1.3-04 (byte-identical prompts, within budget).

### C1.3-c Batch adjacency lookup (PERF-002)
- **Approach:** one SQL query `WHERE (document_id, chunk_index) IN (…)`.
- **Acceptance:** AC-M1.3-05.

### C1.3-d Similarity semantics (DEF-017)
- **Approach:** normalize embeddings at write and query time (or assert unit norm within 1e-3), document similarity = cosine; single SQL path for API and debug; threshold kept configurable and marked "uncalibrated" until M4.
- **Acceptance:** AC-M1.3-07. A bounded live check of real Gemini norms requires HD-16.

### C1.3-e Prompt template fix (DEF-018)
- **Approach:** remove the stray `$`; snapshot test of the rendered prompt.

### C1.3-f Typed, versioned API contract (DEF-019)
- **Approach:** request/response DTOs for `/api/rag/v1/ask` keeping all existing fields (`query`, `response`, `processingTimeMs`, `service`, `features`) and adding `outcome`, `citations[]` (document, chunk id, index, score), `strategy`, `traceId`; `enhanced` as boolean (string accepted for compatibility); remove the silent default query on GET (400 when missing) per HD-06; OpenAPI document.
- **Acceptance:** AC-M1.3-06 contract tests.

### C1.3-g Timeouts and resilience (PERF-004)
- **Approach:** connect/read timeouts on embedding and chat clients; bounded retries with jitter for idempotent embedding calls only; circuit breaker optional; streaming responses deferred to M3.1.

### C1.3-h Configuration hygiene (DEF-021)
- **Approach:** remove or implement each ignored key; `@ConfigurationProperties` with validation; startup log of effective (non-secret) settings.

## 6. M1.4 — Security, safety & baseline CI

| Correction | Findings | Approach | Acceptance |
|---|---|---|---|
| ~~C1.4-a Debug endpoints~~ | SEC-002 | *Step 1: moved to M1.1 (C1.1-g)* | AC-M1.4-01 (in M1.1) |
| C1.4-b Minimal access control and cost guard | SEC-001 | Spring Security API-key filter on `/api/**` (dev profile key from env), per-key rate limit, daily call budget counter; OIDC in M3.2 (HD-11) | AC-M1.4-02 |
| C1.4-c Content-free logging | SEC-003 | INFO default; no query/document text; `show-sql=false`; log ids and sizes | Log-capture test |
| C1.4-d Dependency remediation | SEC-004 | Upgrade within Spring Boot 3.5.x, Spring AI GA, Camel 4.x, POI, Angular patch per HD-08; OSV-Scanner + npm audit in CI with a triage file. *Step 1:* Spring Boot patch + Spring AI GA (SEC-004a) at the **beginning of M1.3**, earlier if a triaged advisory is exploitable here; the rest (SEC-004b) in M1.4 | AC-M1.4-03; AC-M1.3-08 |
| C1.4-e File safeguards | SEC-005 | Max file size, extension + magic bytes, POI `ZipSecureFile` limits, PDF page cap | Tests with oversized/zip-bomb fixtures |
| C1.4-f Secret/config hygiene | SEC-006 | API key in `x-goog-api-key` header; DB bound to 127.0.0.1; no default passwords; `.env.example` committed. *Step 1:* SEC-006a (127.0.0.1, no default password, tests without `.env`) in M1.1; SEC-006b (header, agent allow-list review) here. `.env.example` is committed by baseline PR #9 | Secret scan (gitleaks) in CI |
| C1.4-g Repository content exposure | SEC-007 | Store paths relative to the ingestion root; act on HD-03 for third-party PDFs | Metadata test; repo review |
| C1.4-h CORS from configuration | SEC-010 | Allowed origins/methods from properties | Test |
| C1.4-i UI fixes (no redesign) | DEF-022, TEST-001 | Provide HttpClient in tests; fix title test; wire `fileReplacements`; `aria-live` region; stable `track` key | AC-M1.4-05 |
| ~~C1.4-j Hermetic tests~~ | TEST-003 | *Step 1: moved to M1.1 (C1.1-f)* | AC-M1.4-04 (in M1.1) |
| C1.4-k CI | TEST-004 | Workflow for all modules + frontend on PRs and pushes; Testcontainers; BOM/secret/dependency checks | AC-M1.4-06 |
| C1.4-l Dead code and dependency conflicts | ARCH-002 | Remove `RagController.javaold`, unused `IngestionService`/`DocumentProcessor`/`ChunkingService` (after confirming, HD-04), stray `poi-ooxml-schemas` | Build + tests |
| C1.4-m Documentation truth | DOC-001 | README states only verified commands; CI smoke executes them | AC-M1.4-07 |
| C1.4-n Minimum health and operational metrics (*Step 1, mandatory*) | ARCH-004a (ARCH-004 stays M3.1) | Spring Boot Actuator liveness/readiness with DB check; Micrometer request count, error count and latency for both services | AC-M1.4-08 |

**Preserve in M1.4:** current chat flow; `POST /api/rag/v1/ask {query}` works with the dev API key.
**Exclusions:** OIDC/roles (M3.2), full budgets/admin UI (M18), UI redesign (M3.1+/M19).

## 7. Cross-cutting rules for M1

1. No new retrieval strategies, no Graph RAG, no hybrid search, no evaluation service.
2. Every correction lands with a test that failed before the fix (the M0 harnesses are the starting point).
3. Paid model calls only under HD-16; CI uses mocks.
4. One PR per correction group; human review per sub-milestone.

## 8. Findings intentionally not in M1

| Finding | Milestone | Reason |
|---|---|---|
| ARCH-003 duplicated embedding stacks | M2 | Needs the provider abstraction design |
| DOC-002 engineering standards | M2 | M2 theme |
| DOC-003 stale diagrams | M2 | Replace after M1 changes settle |
| ARCH-004 observability | M3.1 | Instrumentation with the strategy registry; minimum health/metrics slice ARCH-004a in M1.4 (*Step 1*) |
| SEC-008 prompt injection | M3.1 | Needs evaluation to measure mitigations |
| TEST-005 evaluation runner | M3.1 | First runner, with reproducible retrieval and generation baseline measurements (M3); general-purpose evaluation framework in M4 |
| ARCH-005 single global corpus | M3.2 | Requires KB/identity model |
| PERF-003 true streaming readers | M6.3 | Size limits in M1.4 mitigate meanwhile |
| PERF-001 batched embeddings | M7 | Provider batching API + rate limits |

## 9. Estimated effort (indicative, single developer)

| Sub-milestone | Size |
|---|---|
| M1.1 | S–M |
| M1.2 | M |
| M1.3 | M |
| M1.4 | M–L |
