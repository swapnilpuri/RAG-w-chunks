# Proposed Target Architecture (PROPOSED)

> **Status:** M0 deliverable — **PROPOSED**, pending human review. Nothing in this document exists yet unless marked EXISTING. Diagrams `diagrams/05-*` to `diagrams/10-*` are titled **PROPOSED**.

## 1. Architectural drivers

| Driver | Source |
|---|---|
| Measurability of every strategy | Vision O2, FR-REVAL/GEVAL/CE |
| Preserve the working Java/Spring/pgvector baseline | M0 constraint; EXISTING_CAPABILITY_ASSESSMENT |
| Explainability (citations, traces) | FR-CHAT, FR-OBS |
| Cost control for paid models | NFR-COST, SEC-001, DEF-014 |
| Incremental delivery by one maintainer | RSK-11 |

## 2. Style

**Modular monolith first, services where a different runtime is justified.** Keep the two Spring Boot applications, extract a shared `rag-core` library (schema ownership, embedding provider abstraction, chunk model — HD-04), and add at most one Python evaluation worker (HD-09) when judged metrics need Python libraries. No message broker until ingestion throughput requires it.

## 3. System context — [05-proposed-system-context.puml](diagrams/05-proposed-system-context.puml)

Actors: end user, KB owner, evaluator, administrator. External systems: model providers behind a provider abstraction (Gemini today; local models optional), identity provider (OIDC, HD-11), optional object storage (HD-12), optional tracing backend (HD-14), CI.

## 4. Containers — [06-proposed-containers.puml](diagrams/06-proposed-containers.puml)

| Container | Status | Responsibility |
|---|---|---|
| Studio UI (Angular) | EXISTING → extended | Chat, KB management, evaluation, experiments, admin (WF-001..WF-028) |
| API / query service (`demorag` evolved) | EXISTING → extended | Auth, strategy registry, retrieval pipelines, generation, citations, traces |
| Ingestion service | EXISTING → extended | Upload API + folder polling, extraction, chunking strategies, embedding jobs, index lifecycle |
| `rag-core` library | PROPOSED | Shared schema (Flyway), entities, provider interfaces, chunk/citation model |
| Evaluation worker | PROPOSED (HD-09) | Dataset runs, deterministic metrics (Java or Python), judged metrics, synthetic generation |
| PostgreSQL + pgvector (pinned) | EXISTING → upgraded | Documents, versions, chunks, vectors (halfvec index), FTS (HD-10), evaluation store, registries |
| Graph store | PROPOSED (HD-17) | Apache AGE in the same PostgreSQL, or Neo4j |
| Object storage | PROPOSED (HD-12) | Original files and extracted text, if the file system is not enough |
| Tracing backend | PROPOSED (HD-14) | OpenTelemetry → Langfuse or a generic OTEL backend |

## 5. Key designs

### 5.1 Strategy registry ([07-proposed-advanced-retrieval-pipeline.puml](diagrams/07-proposed-advanced-retrieval-pipeline.puml))

A retrieval strategy is a versioned configuration of stages: *query transform → retrievers (dense / sparse / graph) → fusion → rerank → context builder → generator → post-checks*. Each stage is an interface with implementations; the registry stores the configuration and its evaluation history. The existing Basic and Enhanced pipelines become the first two registered strategies (`baseline-dense-v1`, `baseline-adjacent-v1`) after M1 corrections.

### 5.2 Graph RAG ([08-proposed-graph-rag-pipeline.puml](diagrams/08-proposed-graph-rag-pipeline.puml))

Extraction jobs read chunks, extract entities/relations with provenance (chunk id + span), resolve entities against an ontology, and write versioned graph snapshots. Graph retrieval (entity linking → neighbourhood/path expansion → community summaries) feeds the same fusion and context builder as vector retrieval.

### 5.3 Continuous evaluation ([09-proposed-continuous-evaluation-workflow.puml](diagrams/09-proposed-continuous-evaluation-workflow.puml))

PR → CI runs unit/integration tests + deterministic retrieval evaluation on a small frozen dataset with mocked or cached model outputs → gate on regression thresholds. Nightly/manual → full evaluation with live models under a budget → results stored and compared to the promoted baseline → report and alerts.

### 5.4 Model & index lifecycle ([10-proposed-model-index-lifecycle.puml](diagrams/10-proposed-model-index-lifecycle.puml))

States: *registered → shadow (built, not serving) → evaluated → promoted (serving) → retired*, with rollback to the previous promoted version. Applies to embedding models, vector indexes, prompts, chat models and strategies.

### 5.5 Error vs abstention

Every pipeline result carries `outcome ∈ {ANSWERED, ABSTAINED_NO_EVIDENCE, FAILED}`. FAILED never triggers a generation call and maps to an HTTP 5xx/503 with a stable error code, no provider message (DEF-013, DEF-014, SEC-009).

## 6. Vector index strategy (C1)

**Problem (verified):** pgvector cannot build HNSW or IVFFlat indexes on `vector` columns over 2000 dimensions. `init.sql:34-36` creates HNSW on `vector(3072)`; init fails on the repository image (pgvector 0.5.1) and on pgvector 1.0.0 (`HINT: Use halfvec or binary quantization`). Without an index all queries are sequential scans.

| Option | Index works? (verified on pgvector 1.0.0) | Re-embedding | Quality impact | Storage / speed | Notes |
|---|---|---|---|---|---|
| A. Keep `vector(3072)`, exact search only | n/a (Seq Scan) | No | None (exact) | Linear scan; fine for thousands of chunks, poor beyond ~10⁵ | Simplest; acceptable for the current corpus size |
| B. **`vector(3072)` column + HNSW on `(embedding::halfvec(3072))`** | **Yes** — index created and used in the plan | No | Small: half-precision distances; mitigated by exact rerank | Index 23 MB for 3000 rows (synthetic); planner uses it when query uses the same cast | **Recommended** |
| C. B + exact rerank of top N×k candidates with full-precision vectors | Yes | No | ≈ none after rerank | Extra cost proportional to N×k | Recommended as part of B |
| D. Reduce dimensions to 1536 or 768 (`outputDimensionality`) and index `vector(d)` | Yes | **Yes, full** | Unknown; must be evaluated (M7) | Smaller, faster | Defer to M7 experiment |
| E. Binary quantization HNSW + rerank | Yes | No | Larger loss before rerank | Smallest index | Optional M7 experiment |
| F. Store `halfvec(3072)` only | Yes | No (cast on write) | Precision loss everywhere | Half storage | Not recommended: loses exact rerank |

Synthetic check: on 3000 random unit vectors the halfvec HNSW returned recall@10 = 0.905 vs exact search (default `ef_search`). Random data is a worst case and **not representative**; real recall must be measured on the evaluation set in M1.1/M7 with tuned `ef_search`.

**Recommendation (HD-01):** Option B + C in M1.1, delivered as a Flyway migration, with pgvector pinned (image `pgvector/pgvector:pg17` or a digest, pgvector ≥ 0.8 for iterative index scans with filters). Keep one source of truth for dimensions (DEF-004). Option D/E become M7 experiments.

**Migration/rollback:** additive (new index on an expression; no column change); rollback = drop index. Existing local databases created by the old `init.sql` have no vector index, so the migration applies cleanly; Flyway baseline-on-migrate for existing DBs.

> **M0.1 corrected conclusion:** That statement holds only for databases first initialised from `init.sql` at `43d1e36` or later. The local volume `document-streaming-ingestion-service_postgres_data` was created on 2026-02-19, when `init.sql` (`7bba3a1`) defined `vector(768)` with an IVFFlat cosine index. It runs PostgreSQL 15 / pgvector 0.5.1, which has no `halfvec` (needs pgvector ≥ 0.7). A `pgvector/pgvector:pg17` image cannot open a PostgreSQL 15 data directory. Adopting an existing database therefore needs a schema conformance check before any baseline, a same-major (pg15) pgvector upgrade or a dump/restore, and possibly re-embedding if the stored vectors are 768-dim. Flyway Community does not execute undo scripts, so rollback is a manual, documented script. See [M0_RECONCILIATION_REPORT.md](../milestones/M0/M0_RECONCILIATION_REPORT.md) §3 (HD-01, HD-04).

**Compatibility:** query SQL must use the same expression `embedding::halfvec(3072) <#> :q::halfvec(3072)` for the planner to use the index; the exact rerank uses the original `vector` column.

## 7. Other technical choices (summary; details in [TECHNOLOGY_ASSESSMENT.md](TECHNOLOGY_ASSESSMENT.md))

| Topic | Proposal | Decision |
|---|---|---|
| Sparse search | PostgreSQL FTS (`tsvector` + GIN) first; OpenSearch only if FTS fails evaluation | HD-10 |
| Graph | Apache AGE (same DB) spike vs Neo4j | HD-17 |
| Evaluation runtime | Java for deterministic metrics; Python worker for judged metrics if libraries justify it | HD-09 |
| Identity | API key (M1.4) → OIDC/Keycloak (M3.2) | HD-11 |
| Tracing | OpenTelemetry instrumentation; backend Langfuse or generic | HD-14 |
| JDK | Pin 21 LTS (POM target) or move to 25 LTS | HD-02 |

## 8. Existing vs proposed — quick reference

| Element | EXISTING | PROPOSED |
|---|---|---|
| Schema management | `init.sql` | Flyway in `rag-core` |
| Vector index | Fails (none) | halfvec expression HNSW + exact rerank |
| Document identity | filename | KB + content hash + logical name + version |
| Retrieval | 2 hard-coded services | Strategy registry |
| Response | untyped map, no citations | typed DTO with citations, scores, strategy, trace id, outcome |
| Evaluation | data only | evaluation store + runner + CI gate |
| Security | none | API key → OIDC, roles, rate limit, budget |
