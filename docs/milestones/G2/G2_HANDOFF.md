# G2 handoff — M2, M3.1 and M3.2 (consolidated draft PR)

- **Branch:** `feature/g2-m2-m3-measurable-identity`, from `main` @ `3f6de09f4fbc7b7f542f13e442859271929e3a50` (PR #18, post-merge verified; DECISION_REGISTER §H).
- **Authority:** general M2 AUTHORIZED_TO_PROCEED toward G2 (owner, 2026-12-12). Mandatory approvals preserved.
- **Status:** IN PROGRESS. This record is updated at every checkpoint. The PR is a draft and is never merged automatically.
- **Decisions needed:** `G2_DECISION_PACKAGE.md` (nothing in it is approved).

## 1. Constraints honoured

- No protected legacy database access (`pgvector-db` and `document-streaming-ingestion-service_postgres_data` are untouched). Every database test uses disposable PostgreSQL 17 + pgvector 1.0.0 containers on an internal network.
- No paid or external provider calls (egress is blocked and probed in the DB lane), no model training, no production deployment, no automatic merge.
- No new Maven artifact, plugin, npm package or image.
- No test weakened. Every changed assertion is recorded in `docs/milestones/M3/SUPERSEDED_TEST_ASSERTIONS.md` (SA-M3-01 … SA-M3-15), with its reason.

## 2. Delivered

| Area | Delivered | Evidence |
|---|---|---|
| M2 architecture | ADR-0003 … ADR-0011; engineering standards, quality gates, testing standards, security architecture, threat model, migration conventions, definition of done | `docs/architecture/decisions/`, `docs/engineering/` |
| `rag-core` module (ARCH-003) | Content-addressed registry ids (`kind:name:sha16`, 64-bit `content_key`), canonical JSON, embedding profiles, knowledge-base ids, source spans | `rag-core` unit tests |
| V4 migration | Registry, chunk provenance (`embedding_profile_key`, source spans), execution traces with a bounded purge function, append-only usage ledger | `RegistryGrantsIT`, `FreshDatabaseMigrationIT`, conformance FULL CONFORMS |
| V5 migration | Knowledge bases (`kb-default`), `kb_id` on documents and chunks with a composite FK, grants, document ACLs, role assignments, audit events | `KnowledgeBaseScopeMigrationIT` (lossless upgrade, rollback refusals, V5→V4→V5) |
| Rollbacks | `rollback-v5.sql` refuses when it would widen access; `rollback-v4.sql` refuses while V5 is applied | same |
| Ingestion provenance | Each chunk records its embedding profile and its exact `[start, end)` span | `IngestionDatabaseIT` |
| M3.2 scope and authorization | API-key subjects, scope resolution, the scope predicate in every retrieval statement (index-ordered stage 1 unchanged), `kb` / `knowledgeBaseIds` request fields | `AuthorizationProbingIT` (0 out-of-scope chunks over 200 probes, a third adversarial), `RetrievalBenchmarkIT` |
| M3.1 traces | W3C `traceparent` / `X-Trace-Id`, async bounded trace writer (REDACTED by default; FULL only for loopback dev), trace API (owner or ADMIN; others get NOT_FOUND), hourly bounded purge | `TraceAccessIT`, `TraceRedactionTest`, `TraceCaptureGuardTest`, `TraceWriterTest` |
| M3.1 metrics | `rag.query.requests`, `rag.query.latency` (histogram), `rag.query.errors` (by error code), `rag.query.stage.latency`, `rag.trace.*`, `rag.budget.rejections`, `rag.usage.tokens`, `rag.usage.cost` | `QueryMetricsExportTest` |
| M3.1 durable budgets | Ledger-backed per-request, per-principal daily and global daily budgets; advisory-lock serialisation across instances; versioned price table; fail closed for unpriced models; `BUDGET_EXCEEDED` 429 with `Retry-After` | `UsageBudgetIT`, `PriceTableTest`, `RagApiContractTest`, `EvidenceAssemblyIT` (ledger rows from the real pipeline) |
| M3.1 health | Readiness DOWN within 10 s of a database outage and UP after it; liveness stays UP | `HealthOutageIT` |

## 3. Acceptance criteria status (proposed; the owner decides at G2)

| Criterion | Status | Notes |
|---|---|---|
| AC-M2-01 | PENDING_OWNER_APPROVAL | ADRs in the PR (DR package §1) |
| AC-M2-02 | EVIDENCE_IN_PR | Standards documents written and referenced |
| AC-M2-03 | PENDING_OWNER_REVIEW | Threat model |
| AC-M3.1-01 | NOT_STARTED | Baseline runner (retrieval-only, synthetic embedder) remains |
| AC-M3.1-02 | PARTIAL | Latency, error-class, token and cost meters exported. Dashboards wait for DR-G2-HD14 |
| AC-M3.1-03 | PARTIAL | One trace id on the API response, the stored trace and its steps, and the usage-ledger rows of its provider calls. The UI part waits for the chat-ui work, and the external span export for DR-G2-HD14 |
| AC-M3.1-04 | NOT_STARTED | Citation span endpoint remains (spans are stored for new ingestion; legacy rows are UNAVAILABLE by design) |
| AC-M3.1-05 | EVIDENCE_IN_PR | `HealthOutageIT` |
| AC-M3.1-06 | NOT_STARTED | Depends on the baseline runner and DR-BL-0 |
| AC-M3.2-01 | EVIDENCE_IN_PR | `AuthorizationProbingIT` |
| AC-M3.2-02 | BLOCKED | DR-G2-HD11B |
| AC-M3.2-03 | EVIDENCE_IN_PR | `KnowledgeBaseScopeMigrationIT` |

## 4. Findings resolved in this PR

See G2_DECISION_PACKAGE §4: G2-F-01 (heap width and the HNSW plan) and G2-F-02 (trace building must never fail an answer). Also fixed:

- **G2-F-03.** The problem-detail handler did not cover the trace API, so its NOT_FOUND and INVALID_REQUEST escaped as unhandled exceptions. Found by `TraceAccessIT`.
- **G2-F-04.** A half-specified source span passed the V4 CHECK, because a NULL CHECK result passes. The CHECK was rewritten so that it never evaluates to NULL.

## 5. Remaining before the G2 review

Strategy registry and SPI with the NFR-EXT-001 architecture test; citations/spans and `/retrieve`; admin API with audit events; SSE streaming; baseline runner and BASELINE-0; chat-ui shell and wireframes WF-001/012/014/015/023/025/026/028; CI additions (rag-core test evidence, documentation reference check).

## 6. Verification log

| Checkpoint | Commit | Unit lane (offline) | DB lane | CI |
|---|---|---|---|---|
| CP-G2-1 | `19a6fb1` | pass | – | run 49008946446 success |
| CP-G2-2 | (this checkpoint) | rag-core 29, migrations 27, demorag 247, ingestion 141: all pass | migrations 51, demorag 35, ingestion 28: all pass (readiness DOWN in 6–9 ms; HNSW stage 1 at 3 of 4 settings incl. (10,10); default recall@10 1.000) | pending (exact head in the PR body) |
