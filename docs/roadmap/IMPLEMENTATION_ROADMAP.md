# Implementation Roadmap (reconciled)

> **Status:** M0 deliverable — M0/M0.1 conditionally accepted 2026-12-09; reconciled with the approved decisions (HD-01, HD-02, HD-04, HD-07, HD-15, ND-1..ND-3) in M0 baseline step 1 (see [M0_RECONCILIATION_REPORT.md §13](../milestones/M0/M0_RECONCILIATION_REPORT.md#13-post-acceptance-reconciliation-baseline-step-1)). Generated from the JSON/CSV source registers; edit those and regenerate rather than editing tables by hand.
> **Baseline:** branch `cleanup/blog-prep` @ `cc3a174` + uncommitted working tree (see BUILD_AND_TEST_BASELINE.md).

This roadmap starts from the proposed M0–M19 plan. Proposed deviations are listed explicitly in [§ Proposed changes](#proposed-changes-to-the-original-roadmap) and require human approval (HD-15). Milestone-level FR/NFR/finding allocations below are generated from the requirement and finding registers.

## Overview

| Milestone | Name | Phase | Depends on | # FR | # NFR | # Findings | Roadmap change |
|---|---|---|---|---|---|---|---|
| M0 | Discovery & Existing Project Assessment | 1 Foundation & Baseline | — | 0 | 0 | 0 | — |
| M1 | Corrective Baseline Implementation (umbrella) | 1 Foundation & Baseline | M0 acceptance; baseline PR merged; HD-01, HD-02, HD-04, HD-07, ND-1, ND-3 (approved); later gates per sub-milestone | 0 | 0 | 0 | Split into four sub-milestones (proposed). |
| M1.1 | Build, database & environment corrections | 1 Foundation & Baseline | M0 acceptance; baseline PR merged (HD-07, ND-1); HD-01 (index strategy), HD-02 (Java 21), HD-04 (migrations) approved; ND-3 (preserve legacy volume) | 1 | 3 | 7 | New sub-milestone (proposed). |
| M1.2 | Ingestion & chunking correctness | 1 Foundation & Baseline | M1.1 | 9 | 2 | 10 | New sub-milestone (proposed). |
| M1.3 | Retrieval, context & error-handling correctness | 1 Foundation & Baseline | M1.1 | 8 | 3 | 11 | New sub-milestone (proposed). |
| M1.4 | Security, safety & baseline CI corrections | 1 Foundation & Baseline | M1.1 (CI needs migrations), M1.2, M1.3 | 4 | 8 | 12 | New sub-milestone (proposed). Pulls a minimal security boundary forward from M18. |
| M2 | Architecture & Engineering Standards | 1 Foundation & Baseline | M1 | 0 | 3 | 3 | — |
| M3 | Measurable Baseline RAG (umbrella) | 1 Foundation & Baseline | M2 | 0 | 0 | 0 | Split into M3.1 (instrumentation/registry/citations) and M3.2 (identity & access baseline) — proposed so authorization precedes new data-access capabilities (M6 upload). |
| M3.1 | Instrumented baseline, strategy registry & citations | 1 Foundation & Baseline | M2 | 27 | 7 | 3 | New sub-milestone (proposed); introduces baseline instrumentation by M3 as required. |
| M3.2 | Identity & access baseline | 1 Foundation & Baseline | M3.1 | 4 | 6 | 1 | New sub-milestone (proposed). |
| M4 | Evaluation Framework (umbrella) | 2 Evaluation Engineering | M3 | 1 | 0 | 0 | Split into M4.1/M4.2 (proposed). |
| M4.1 | Deterministic evaluation & regression checks | 2 Evaluation Engineering | M3.1 | 18 | 1 | 0 | New sub-milestone (proposed); begins automated regression checks in M4 as required. |
| M4.2 | Model-judged evaluation & calibration | 2 Evaluation Engineering | M4.1; authorization for judge model usage (paid or local) | 12 | 1 | 0 | — |
| M5 | Synthetic Query Generation | 2 Evaluation Engineering | M4.1 | 12 | 0 | 0 | — |
| M6 | Advanced Chunking & Document Processing (umbrella) | 3 Advanced Ingestion & Retrieval | M5, M3.2 | 0 | 0 | 0 | Split into M6.1/M6.2/M6.3 (proposed). |
| M6.1 | Knowledge bases & document lifecycle | 3 Advanced Ingestion & Retrieval | M3.2 | 10 | 1 | 0 | — |
| M6.2 | Advanced chunking strategies | 3 Advanced Ingestion & Retrieval | M6.1, M4.1 | 12 | 0 | 0 | — |
| M6.3 | Extended extraction (HTML, OCR, tables, large files) | 3 Advanced Ingestion & Retrieval | M6.1 | 3 | 1 | 1 | — |
| M7 | Embedding & Vector Optimization | 3 Advanced Ingestion & Retrieval | M6.2, M4.1 | 22 | 5 | 1 | — |
| M8 | Sparse & Hybrid Search | 3 Advanced Ingestion & Retrieval | M7 | 6 | 0 | 0 | — |
| M9 | Reranking & Query Optimization | 3 Advanced Ingestion & Retrieval | M8, M6.2 | 17 | 0 | 0 | — |
| M10 | Knowledge Graph Construction (umbrella) | 4 Graph RAG | M6.1, M4 | 0 | 0 | 0 | Split (proposed). |
| M10.1 | Graph infrastructure & extraction | 4 Graph RAG | M6.1; HD-17 graph-store ADR approved before any M10.1 implementation | 5 | 0 | 0 | — |
| M10.2 | Ontology, resolution, versioning & consistency | 4 Graph RAG | M10.1 | 7 | 0 | 0 | — |
| M11 | Graph RAG & Graph Evaluation | 4 Graph RAG | M10.2, M5 | 11 | 1 | 0 | Consider splitting M11.1 (retrieval) / M11.2 (evaluation) if graph gold creation is slow. |
| M12 | Hybrid Graph Vector Search | 4 Graph RAG | M11, M8 | 4 | 0 | 0 | — |
| M13 | Adaptive & Corrective RAG | 5 Intelligent RAG | M9, M12 (optional) | 6 | 0 | 0 | — |
| M14 | Self-reflective & Agentic RAG | 5 Intelligent RAG | M13 | 3 | 0 | 0 | Consider M14.1 self-reflective / M14.2 agentic (proposed if scope grows). |
| M15 | Model Lifecycle & Fine-tuning | 6 Model & Index Lifecycle | M7, M4.2 | 3 | 0 | 0 | Fine-tuning made conditional (proposed). |
| M16 | Automated Regression Gates | 7 Continuous Evaluation & LLMOps | M4, M15 | 7 | 0 | 0 | Builds on regression checks started in M4.1 (no longer first introduction). |
| M17 | Observability & Continuous Improvement | 7 Continuous Evaluation & LLMOps | M16 | 5 | 0 | 0 | Builds on M3.1 baseline instrumentation. |
| M18 | Security & Production Hardening | 8 Production Readiness | M17 | 1 | 5 | 0 | Comprehensive policies only; boundaries introduced earlier (M1.4, M3.2). |
| M19 | Production Deployment & Acceptance | 8 Production Readiness | M18 | 1 | 2 | 0 | — |

## Proposed changes to the original roadmap

| # | Change | Rationale |
|---|---|---|
| RC-1 | Split M1 into M1.1 (build/DB/env), M1.2 (ingestion/chunking), M1.3 (retrieval/errors), M1.4 (security/CI) | 40 of 49 findings allocated to M1; independent review and rollback per area |
| RC-2 | Split M3 into M3.1 (instrumentation, strategy registry, citations, baseline runner) and M3.2 (identity & access baseline) | Baseline instrumentation by M3; authorization before new data-access capabilities (M6.1 upload) |
| RC-3 | Split M4 into M4.1 (deterministic metrics + CI regression check) and M4.2 (judged metrics + calibration) | Executable evaluation and first regression checks early without waiting for judge calibration |
| RC-4 | Split M6 into M6.1 (KB & document lifecycle), M6.2 (chunking strategies), M6.3 (extended extraction) | Lifecycle (versioning, deletion) is a prerequisite for graph provenance; OCR/tables are separable |
| RC-5 | Split M10 into M10.1 (graph infra & extraction) and M10.2 (ontology, resolution, versioning, consistency) | Large scope; extraction quality must be measured before resolution/versioning |
| RC-6 | Introduce minimal model/prompt registry and versioned pipeline configs in M3.1 (full lifecycle stays M15) | Experiments from M4 need immutable config/prompt versions |
| RC-7 | Pull minimal security boundary (debug removal, API key/localhost, rate limits, redaction, cloud-disabled default) into M1.4 | Verified exposure (SEC-001/002); paid-call abuse risk |
| RC-8 | Make fine-tuning in M15 conditional on evidence (HD-13) | Avoid MLflow/training infrastructure unless justified |
| RC-9 | Treat M16/M17 as hardening of gates/observability started in M4.1/M3.1 | Progressive introduction requirement |
| RC-10 | Optional further splits: M11 (retrieval/evaluation), M14 (self-reflective/agentic) | Decide at M10/M13 planning based on measured velocity |

## Cross-cutting progression

| Concern | Introduced | Strengthened | Comprehensive |
|---|---|---|---|
| Security & authorization | M1.4 (boundary, safe defaults) | M3.2 (OIDC, KB ACLs), every data-access milestone adds authZ tests | M18 |
| Observability | M1.4 (structured logs, redaction) | M3.1 (metrics, traces, health, cost) | M17 |
| Evaluation | M3.1 (baseline runner, abstention) | M4.1/M4.2; every retrieval milestone M6–M14 reports deltas vs approved baseline | M16 |
| Regression gates | M4.1 (CI check vs Baseline-0) | M4.2 (security gate) | M16 (full trigger matrix) |
| Promotion control | M4.1 (no automatic escalation policy) | M7 (index blue/green) | M15/M16 |

## Milestone details

### M0 — Discovery & Existing Project Assessment

- **Objective:** Establish an evidence-based baseline, requirements, roadmap and corrective plan.
- **Scope:** Repository assessment, runtime verification in isolation, findings, FR/NFR, metric catalog, target architecture proposal, UI inventory, roadmap reconciliation, M1 plan.
- **Explicitly out of scope:** Any code, schema, CI or configuration change; paid provider calls; commits.
- **Dependencies:** —
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** —
- **Contract changes:** None
- **Database migration implications:** None
- **UI dependencies:** None
- **Security requirements:** Security assessment only
- **Evaluation requirements:** None executed (no runner exists)
- **Testing requirements:** Scratch-only harnesses; no repository tests added
- **Functional requirement allocations:** —
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M0 checklist in docs/milestones/M0/M0_ACCEPTANCE_CHECKLIST.md
- **Human approval gates:** Human approval of findings, architecture direction, requirements, roadmap and M1 plan
- **Deliverables:** docs/ package (this review package)

### M1 — Corrective Baseline Implementation (umbrella)

- **Objective:** Fix verified defects so the existing system builds, initializes, ingests and answers correctly and safely.
- **Scope:** Delivered as M1.1–M1.4 (see sub-milestones).
- **Explicitly out of scope:** New RAG features, new strategies, UI redesign, graph, hybrid search, evaluation service.
- **Dependencies:** M0 acceptance; baseline PR merged; HD-01, HD-02, HD-04, HD-07, ND-1, ND-3 (approved); later gates per sub-milestone
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** See sub-milestones
- **Contract changes:** Additive only
- **Database migration implications:** Flyway baseline + index migration
- **UI dependencies:** Minimal chat fixes
- **Security requirements:** Minimal boundary (M1.4)
- **Evaluation requirements:** Deterministic regression tests only
- **Testing requirements:** Unit + Testcontainers integration
- **Functional requirement allocations:** —
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** —
- **Acceptance criteria:** All M1.x acceptance criteria PASS
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Code + tests + updated README
- **Roadmap change (proposed):** Split into four sub-milestones (proposed).
- **Reconciliation (M0 baseline step 1, approved HD-15):** Split into M1.1–M1.4 approved (HD-15). 40 findings remain in M1 (M1.1 7, M1.2 10, M1.3 11, M1.4 12).

### M1.1 — Build, database & environment corrections

- **Objective:** Reproducible build and a schema that initializes cleanly with a working vector index strategy.
- **Scope:** BOM prevention: `.editorconfig`, explicit source encoding, CI BOM check (DEF-001; corrective BOM removal delivered by the baseline PR); permanent Java 21 enforcement, Maven Enforcer `[21,22)` + Maven wrapper (DEF-003); single embedding-dimension source + startup check (DEF-004); pinned pgvector ≥ 0.8 image + root compose (ARCH-001); centralized, independently executable Flyway `database-migrations` module as sole schema owner (HD-04); halfvec HNSW candidate retrieval with exact full-precision cosine rerank, configurable candidates and `ef_search`, exact-search reference path (HD-01, DEF-002); exact-vs-ANN recall benchmark (MET-R-010); database adoption procedure and read-only legacy schema assessment (ND-3); security and test-isolation corrections: `test` profile without `.env` or file polling, debug controller dev-only, no default DB password, DB bound to 127.0.0.1 (TEST-003, SEC-002, SEC-006a); minimal CI (TEST-004a).
- **Explicitly out of scope:** Re-embedding; any write to, migration of or adoption of the preserved legacy volume without separate approval (ND-3); PostgreSQL major upgrade of existing volumes; dependency upgrades (M1.3/M1.4); new tables beyond index/migration metadata.
- **Dependencies:** M0 acceptance; baseline PR merged (HD-07, ND-1); HD-01 (index strategy), HD-02 (Java 21), HD-04 (migrations) approved; ND-3 (preserve legacy volume)
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids; existing data in user databases (migration must be non-destructive)
- **Architecture dependencies:** Central `database-migrations` module owns Flyway (HD-04); services run Flyway validate only; `rag-core` code sharing stays an M2 decision
- **Contract changes:** None
- **Database migration implications:** V1 baseline (existing DDL minus failing index), V1.1 missing secondary indexes, V2 halfvec HNSW index (`CREATE INDEX CONCURRENTLY`); explicit one-time adoption of existing DBs after conformance check and backup (no permanent `baselineOnMigrate`); manual rollback SQL; no data rewrite, no re-embedding
- **UI dependencies:** None
- **Security requirements:** Pinned image digests; DB bound to 127.0.0.1; no default DB password; debug endpoints dev-only; tests never load `.env` and make no provider calls
- **Evaluation requirements:** ANN+rerank recall@k vs exact search on generated vectors at several `ef_search`/candidate settings
- **Testing requirements:** Testcontainers: fresh init, adoption on legacy-variant fixtures, index usage (EXPLAIN), `ef_search` ≥ candidates; hermetic tests with blocked egress; minimal CI on JDK 21
- **Functional requirement allocations:** FR-EMB-010
- **Non-functional requirement allocations:** NFR-CON-002, NFR-PORT-001, NFR-REPRO-002
- **Findings addressed:** DEF-001, DEF-002, DEF-003, DEF-004, ARCH-001, TEST-003, SEC-002
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M1.1-01 `mvn -B clean verify` passes from root on JDK 21; Maven Enforcer `[21,22)` fails fast on any other JDK; AC-M1.1-02 Fresh `docker compose up` initializes schema with 0 errors (Testcontainers test); AC-M1.1-03 Explicit adoption of an existing DB only after conformance check and verified backup: on fixtures built from legacy init.sql variants V0a/V0b, adoption causes no data loss (row counts and content checksums equal); no permanent baselineOnMigrate; AC-M1.1-04 halfvec HNSW candidate query uses the index (EXPLAIN); candidates, top-K and ef_search configurable (ef_search ≥ candidates); exact cosine rerank; recall@k vs exact search reported on generated vectors; AC-M1.1-05 Dimension mismatch fails fast with classified error; AC-M1.1-06 Minimal CI: root reactor build and tests on JDK 21 for every PR and branch, BOM check, no secrets and no provider egress; failure blocks merge; AC-M1.1-07 Legacy schema assessment of the preserved volume is read-only and documented (schema, dimension, extension and PG versions, row counts); verified pg_dump backup restore-tested in a disposable container before any adoption; no write to the legacy volume without separate approval; AC-M1.4-01 /api/debug/** 404 in default profile; AC-M1.4-04 Tests pass without .env and with network egress to providers blocked
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization; HD-01, HD-02, HD-04, HD-07, ND-1, ND-3 approved (2026-12-09); migration scripts reviewed before merge; no action on the legacy volume without separate approval
- **Deliverables:** `database-migrations` module, compose, enforcer config, minimal CI workflow, test profile, tests, ADR-001 (vector index), legacy schema assessment and adoption/backup procedure
- **Roadmap change (proposed):** New sub-milestone (proposed).
- **Reconciliation (M0 baseline step 1, approved HD-15):** Gains TEST-003 and SEC-002 (from M1.4), SEC-006a and TEST-004a (split parts), minimal CI, permanent Java 21 enforcement and database adoption / legacy schema assessment. DEF-001 corrective part delivered by baseline PR #9, counted and closed once here. 7 findings.

### M1.2 — Ingestion & chunking correctness

- **Objective:** Correct, idempotent, observable ingestion with sound chunk overlap and content identity.
- **Scope:** Overlap fix + invariants (DEF-005, DEF-006, DEF-007); transaction semantics and memory (DEF-008); empty-content rejection (DEF-009); content hash + duplicate policy (DEF-010); Camel move/cleanup (DEF-011); failure capture + retry, and closing parser input streams on constructor/extraction failure (DOCX/XLSX handle leak noted in baseline PR #9) (DEF-012); BOM stripping in extraction + dataset cleanup (DEF-020); test hardening (TEST-002).
- **Explicitly out of scope:** Versioning, upload API, new chunking strategies, OCR.
- **Dependencies:** M1.1
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids; chunk ids of existing rows (re-chunking only via explicit reprocess)
- **Architecture dependencies:** Ingestion job table; hashing utility
- **Contract changes:** None (ingestion is file-based)
- **Database migration implications:** V3: content_hash columns, ingestion_job table (additive, nullable for existing rows)
- **UI dependencies:** None
- **Security requirements:** Ingestion safety limits deferred to M1.4
- **Evaluation requirements:** Chunk-invariant property tests
- **Testing requirements:** Unit, property-based (jqwik), Testcontainers ingestion tests with mocked embeddings
- **Functional requirement allocations:** FR-KB-004, FR-KB-005, FR-KB-010, FR-KB-011, FR-KB-016, FR-KB-020, FR-CHK-002, FR-CHK-013, FR-SYN-001
- **Non-functional requirement allocations:** NFR-REL-003, NFR-RES-001
- **Findings addressed:** DEF-005, DEF-006, DEF-007, DEF-008, DEF-009, DEF-010, DEF-011, DEF-012, DEF-020, TEST-002
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M1.2-01 Overlap invariant holds on generated + synthetic corpora (property tests); AC-M1.2-02 No content loss/duplication (reconstruction test); AC-M1.2-03 Empty/whitespace/image-only → FAILED with reason; no READY 0-chunk rows; AC-M1.2-04 Identical content detected by hash; policy applied; 0 provider calls on skip; AC-M1.2-05 N files in → N files in archive/failure, 0 left under input/; AC-M1.2-06 Failure recorded with class; retry idempotent; AC-M1.2-07 Heap bounded for 50 MB text with mocked provider
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization; HD-05 duplicate policy approved
- **Deliverables:** Code, migrations, tests, ADR-002 (ingestion semantics)
- **Roadmap change (proposed):** New sub-milestone (proposed).

### M1.3 — Retrieval, context & error-handling correctness

- **Objective:** Correct and honest retrieval/generation behaviour of both existing strategies.
- **Scope:** First: Spring Boot 3.5.x patch + Spring AI GA (SEC-004a, HD-08), subject to risk-based earlier vulnerability remediation; then error taxonomy + HTTP mapping (DEF-013, SEC-009); deterministic abstention without LLM (DEF-014); token-budgeted, rank-preserving context builder shared by both strategies (DEF-015, DEF-016); normalization guard + documented threshold semantics (DEF-017); prompt template fix + snapshot tests (DEF-018); additive typed DTOs with `sources[]` and `status` (DEF-019); batched adjacency query (PERF-002); timeouts/circuit breaker (PERF-004); bound + validated config (DEF-021).
- **Explicitly out of scope:** Reranking, hybrid search, new strategies, streaming endpoint (M3.1).
- **Dependencies:** M1.1
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids; existing response fields `query/response/processingTimeMs/service/features`
- **Architecture dependencies:** Shared context-builder component; error model
- **Contract changes:** Additive: `status`, `errorCode`, `sources[]`, `strategyId`; missing query → 400 (behaviour change, documented)
- **Database migration implications:** None
- **UI dependencies:** Chat shows error codes distinctly (minimal)
- **Security requirements:** No raw exception text in responses
- **Evaluation requirements:** Abstention + error-class deterministic tests
- **Testing requirements:** Unit, controller contract tests (recorded v1 responses), Testcontainers retrieval tests with synthetic vectors
- **Functional requirement allocations:** FR-EMB-006, FR-RET-001, FR-RET-002, FR-QRY-014, FR-QRY-016, FR-MDL-002, FR-CHAT-014, FR-CHAT-015
- **Non-functional requirement allocations:** NFR-REL-001, NFR-REL-002, NFR-COMP-001
- **Findings addressed:** DEF-013, DEF-014, DEF-015, DEF-016, DEF-017, DEF-018, DEF-019, DEF-021, PERF-002, PERF-004, SEC-009
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M1.3-01 8 error classes map to documented status/code (contract tests); AC-M1.3-02 0 LLM calls on NO_EVIDENCE and error paths; AC-M1.3-03 Harness scenario: all top-K matched chunks present before adjacent chunks; AC-M1.3-04 Prompts byte-identical across runs; ≤ token budget; AC-M1.3-05 Enrichment uses one DB query; AC-M1.3-06 v1 contract tests pass (no removed/renamed fields); AC-M1.3-07 Unit-norm verified at write/query; AC-M1.3-08 Spring Boot patch and Spring AI GA upgrade (SEC-004a) is merged first in M1.3 with the full M1.1 regression suite green, before other M1.3 changes
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization; HD-06 API behaviour changes approved; HD-08 (part a) and HD-16 (live checks) approved
- **Deliverables:** Code, tests, OpenAPI v1 (additive)
- **Roadmap change (proposed):** New sub-milestone (proposed).
- **Reconciliation (M0 baseline step 1, approved HD-15):** Spring Boot and Spring AI upgrades at the beginning of M1.3 (SEC-004a), unless a triaged, exploitable advisory requires earlier remediation. 11 findings (SEC-004 counted in M1.4).

### M1.4 — Security, safety & baseline CI corrections

- **Objective:** Minimal security boundary, safe defaults and CI that covers the whole repository.
- **Scope:** Localhost binding + API key + rate limit (SEC-001); log redaction (SEC-003); remaining dependency upgrades and scan gate (SEC-004b); ingestion safety limits (SEC-005); header-based API key, agent allow-list review, cloud-disabled-by-default flag (SEC-006b, FR-MDL-013); logical source URIs + third-party content decision (SEC-007); CORS externalized (SEC-010); Angular test fixes + env wiring + a11y basics (TEST-001, DEF-022); full CI matrix with security scans (TEST-004b); dead code removal (ARCH-002); README corrections (DOC-001); mandatory minimum health and operational metrics (ARCH-004a).
- **Explicitly out of scope:** OIDC/Keycloak (M3.2), full audit, production hardening.
- **Dependencies:** M1.1 (CI needs migrations), M1.2, M1.3
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Spring Security (minimal), CI workflows; Spring Boot Actuator + Micrometer (minimum slice)
- **Contract changes:** Auth header required when enabled (dev profile open on localhost)
- **Database migration implications:** None
- **UI dependencies:** Chat UI: env wiring, unique track key, aria-live
- **Security requirements:** This milestone
- **Evaluation requirements:** None
- **Testing requirements:** CI: reactor verify, Angular build/test, Testcontainers, OSV/dependency-check, gitleaks, BOM check
- **Functional requirement allocations:** FR-KB-021, FR-MDL-013, FR-CHAT-016, FR-OBS-012
- **Non-functional requirement allocations:** NFR-SEC-001, NFR-SEC-002, NFR-SEC-003, NFR-SEC-004, NFR-PRV-001, NFR-PRV-002, NFR-TST-001, NFR-ACC-001
- **Findings addressed:** DEF-022, SEC-001, SEC-003, SEC-004, SEC-005, SEC-006, SEC-007, SEC-010, TEST-001, TEST-004, ARCH-002, DOC-001
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M1.4-02 Unauthenticated → 401 when security enabled; 429 on rate limit; AC-M1.4-03 No applicable Critical/High advisories (triage record); AC-M1.4-05 Angular tests pass headless; axe: 0 critical; AC-M1.4-06 CI covers all modules + frontend and blocks on failure; AC-M1.4-07 README commands verified by CI smoke; AC-M1.4-08 Mandatory minimum health and operational metrics (ARCH-004a): liveness/readiness with DB check (readiness DOWN on DB outage), request count, error count and latency metrics exported for both services
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization; HD-03 (third-party files), HD-08 (dependency upgrades) approved
- **Deliverables:** Code, CI workflows, updated docs
- **Roadmap change (proposed):** New sub-milestone (proposed). Pulls a minimal security boundary forward from M18.
- **Reconciliation (M0 baseline step 1, approved HD-15):** SEC-002 and TEST-003 moved to M1.1 with AC-M1.4-01 and AC-M1.4-04 (IDs kept). Minimum health and operational metrics (ARCH-004a) are mandatory here. 12 findings.

### M2 — Architecture & Engineering Standards

- **Objective:** Approve target architecture and engineering standards before feature work.
- **Scope:** ADRs for HD-04/09/10/11/12; module structure (`rag-core` shared library); coding/testing standards; definition of done; OpenAPI-first contracts; C4 diagrams; agent instructions (CLAUDE.md/AGENTS.md); coverage target; security architecture (authN/Z design for M3.2).
- **Explicitly out of scope:** Feature implementation.
- **Dependencies:** M1
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Decides service boundaries (Java core, Python evaluation service)
- **Contract changes:** Contract conventions (versioning, problem details)
- **Database migration implications:** Migration conventions
- **UI dependencies:** UI architecture (feature modules, design system) for later screens
- **Security requirements:** Threat model (STRIDE) for target architecture
- **Evaluation requirements:** Evaluation architecture decision
- **Testing requirements:** Standards for unit/integration/contract/E2E/eval tests
- **Functional requirement allocations:** —
- **Non-functional requirement allocations:** NFR-MNT-001, NFR-MNT-002, NFR-TST-002
- **Findings addressed:** ARCH-003, DOC-002, DOC-003
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M2-01 ADRs approved for listed decisions; AC-M2-02 Standards documents merged and referenced; AC-M2-03 Threat model reviewed
- **Human approval gates:** Human architecture approval
- **Deliverables:** ADRs, standards, C4 diagrams, threat model

### M3 — Measurable Baseline RAG (umbrella)

- **Objective:** Make the corrected baseline measurable, observable and access-controlled before adding capabilities. Produces reproducible retrieval and generation baseline measurements.
- **Scope:** Delivered as M3.1 and M3.2.
- **Explicitly out of scope:** Advanced retrieval.
- **Dependencies:** M2
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** —
- **Contract changes:** —
- **Database migration implications:** —
- **UI dependencies:** —
- **Security requirements:** —
- **Evaluation requirements:** —
- **Testing requirements:** —
- **Functional requirement allocations:** —
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** —
- **Acceptance criteria:** All M3.x acceptance criteria PASS
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** —
- **Roadmap change (proposed):** Split into M3.1 (instrumentation/registry/citations) and M3.2 (identity & access baseline) — proposed so authorization precedes new data-access capabilities (M6 upload).
- **Reconciliation (M0 baseline step 1, approved HD-15):** Findings allocated to the umbrella move to M3.1 (SEC-008, TEST-005, ARCH-004).

### M3.1 — Instrumented baseline, strategy registry & citations

- **Objective:** Baseline instrumentation and the first measured baseline of Basic vs Enhanced.
- **Scope:** Strategy registry with versioned configs (FR-RET-020); embedding profile ids (FR-EMB-004); source offsets (FR-CHK-014); structured citations + evidence inspector API (FR-CHAT-002/003); minimal model/prompt registry (FR-MDL-008..011); budgets (FR-MDL-014); Actuator health, Micrometer, OpenTelemetry, structured logs (FR-OBS-*); execution traces; SSE streaming (FR-CHAT-005); baseline retrieval runner on dataset v1 (FR-REVAL-007) + abstention accuracy (FR-GEVAL-004); chat UI: strategy selector, sources panel.
- **Explicitly out of scope:** Python evaluation service, judge metrics, new strategies.
- **Dependencies:** M2
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Observability stack (Prometheus/Grafana/OTel collector) in compose
- **Contract changes:** Additive v1 fields; new `/api/rag/v2` only if ADR decides
- **Database migration implications:** V*: strategy_config, embedding_profile, prompt_version, trace tables; chunk offsets columns (back-filled by reprocess)
- **UI dependencies:** WF-014 (incremental), WF-015 (basic), WF-025 (basic)
- **Security requirements:** Trace redaction defaults
- **Evaluation requirements:** Baseline report v1 (document-level relevance) + abstention; reproducible retrieval and generation baseline measurements (pinned dataset, configuration, prompt and model versions)
- **Testing requirements:** Contract, integration, load-test baseline
- **Functional requirement allocations:** FR-CHK-014, FR-EMB-004, FR-RET-003, FR-RET-020, FR-MDL-008, FR-MDL-009, FR-MDL-010, FR-MDL-011, FR-MDL-014, FR-CHAT-001, FR-CHAT-002, FR-CHAT-003, FR-CHAT-005, FR-CHAT-008, FR-CHAT-009, FR-CHAT-012, FR-REVAL-007, FR-GEVAL-004, FR-OBS-001, FR-OBS-002, FR-OBS-005, FR-OBS-007, FR-OBS-009, FR-OBS-010, FR-OBS-011, FR-OBS-013, FR-OBS-014
- **Non-functional requirement allocations:** NFR-PRV-003, NFR-PERF-001, NFR-PERF-002, NFR-EXT-001, NFR-OBS-001, NFR-OBS-002, NFR-COST-001
- **Findings addressed:** SEC-008, TEST-005, ARCH-004
- **Wireframes first needed:** WF-012, WF-014, WF-015, WF-023, WF-025, WF-026
- **Acceptance criteria:** AC-M3.1-01 Baseline report for both strategies with CIs, zero paid calls in retrieval-only mode; AC-M3.1-02 P50/P95/P99 latency, error-class and token/cost metrics exported; AC-M3.1-03 One trace id spans UI→API→DB→provider; AC-M3.1-04 100% of citations resolve to stored spans; AC-M3.1-05 Health DOWN within 10 s of DB outage; AC-M3.1-06 Reproducible baseline measurements: retrieval and generation baselines recorded with pinned dataset, configuration, prompt and model versions; a re-run reproduces deterministic retrieval metrics exactly and generation metrics within a documented tolerance (generation runs only under approved model-call budget, HD-16)
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization; approval of baseline numbers as Baseline-0
- **Deliverables:** Instrumented services, dashboards, baseline report
- **Roadmap change (proposed):** New sub-milestone (proposed); introduces baseline instrumentation by M3 as required.
- **Reconciliation (M0 baseline step 1, approved HD-15):** Owns SEC-008, TEST-005 and ARCH-004 (full observability, building on the M1.4 minimum slice) and the reproducible retrieval and generation baseline measurements.

### M3.2 — Identity & access baseline

- **Objective:** Authentication, roles and KB-scoped authorization before any new data-access capability.
- **Scope:** Keycloak/OIDC (FR-ADM-001/002); KB/tenant scope column + ACL model (ARCH-005, FR-KB-019, FR-RET-021); audit events for security-relevant actions; UI login (WF-001).
- **Explicitly out of scope:** Full admin console, SSO federation, production IdP.
- **Dependencies:** M3.1
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Keycloak in compose; Spring Security resource server
- **Contract changes:** Bearer token required (dev profile toggle)
- **Database migration implications:** V*: knowledge_base, acl tables; default KB back-fill for existing rows
- **UI dependencies:** WF-001, WF-028 (minimal)
- **Security requirements:** This milestone (authZ tests, probing suite)
- **Evaluation requirements:** Authorization leakage probe added to regression suite
- **Testing requirements:** Security tests, E2E login
- **Functional requirement allocations:** FR-KB-019, FR-RET-021, FR-ADM-001, FR-ADM-002
- **Non-functional requirement allocations:** NFR-SEC-001, NFR-AUTHN-001, NFR-AUTHZ-001, NFR-DAC-001, NFR-TEN-001, NFR-AUD-001
- **Findings addressed:** ARCH-005
- **Wireframes first needed:** WF-001, WF-028
- **Acceptance criteria:** AC-M3.2-01 0 unauthorized chunks in probing suite; AC-M3.2-02 OIDC login E2E; AC-M3.2-03 Existing data assigned to default KB without loss
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization; HD-11 identity provider approved
- **Deliverables:** Security config, migrations, tests
- **Roadmap change (proposed):** New sub-milestone (proposed).

### M4 — Evaluation Framework (umbrella)

- **Objective:** General-purpose evaluation framework (strategy-, dataset- and metric-agnostic), executable evaluation and first regression checks.
- **Scope:** M4.1 deterministic, M4.2 judged.
- **Explicitly out of scope:** —
- **Dependencies:** M3
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** —
- **Contract changes:** —
- **Database migration implications:** —
- **UI dependencies:** —
- **Security requirements:** —
- **Evaluation requirements:** —
- **Testing requirements:** —
- **Functional requirement allocations:** FR-CHAT-010
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** —
- **Acceptance criteria:** All M4.x AC PASS
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** —
- **Roadmap change (proposed):** Split into M4.1/M4.2 (proposed).
- **Reconciliation (M0 baseline step 1, approved HD-15):** General-purpose evaluation framework confirmed in M4 (M4.1 deterministic, M4.2 judged); it builds on the M3 baseline measurements.

### M4.1 — Deterministic evaluation & regression checks

- **Objective:** Reproducible deterministic metrics and a CI regression check against Baseline-0.
- **Scope:** Python evaluation service (HD-09) or Java module; MET-R-001..005,007,008,011, MET-G-007 (DET part), MET-G-008; span/doc/chunk levels; dataset versioning; experiment configs/snapshots/history; CIs; absolute + relative thresholds; CI smoke regression on synthetic set; policy FR-CE-018.
- **Explicitly out of scope:** LLM judges, synthetic generation.
- **Dependencies:** M3.1
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Evaluation service + result store
- **Contract changes:** Evaluation API
- **Database migration implications:** Evaluation result schema (separate schema)
- **UI dependencies:** WF-018 (basic), WF-020 (basic)
- **Security requirements:** Holdout protection design
- **Evaluation requirements:** This milestone
- **Testing requirements:** Metric fixture tests (exact match), reproducibility test
- **Functional requirement allocations:** FR-SYN-010, FR-REVAL-001, FR-REVAL-003, FR-REVAL-004, FR-REVAL-006, FR-GEVAL-003, FR-EXP-001, FR-EXP-002, FR-EXP-003, FR-EXP-011, FR-EXP-013, FR-EXP-015, FR-EXP-016, FR-CE-002, FR-CE-004, FR-CE-005, FR-CE-009, FR-CE-018
- **Non-functional requirement allocations:** NFR-REPRO-001
- **Findings addressed:** —
- **Wireframes first needed:** WF-002, WF-018, WF-020
- **Acceptance criteria:** AC-M4.1-01 Metric fixtures match hand-computed values exactly; AC-M4.1-02 Re-run reproduces identical deterministic metrics; AC-M4.1-03 CI regression check blocks a seeded regression; AC-M4.1-04 Failed gate produces report only (no automatic actions)
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization; thresholds approved
- **Deliverables:** Evaluation service, CI job, reports
- **Roadmap change (proposed):** New sub-milestone (proposed); begins automated regression checks in M4 as required.

### M4.2 — Model-judged evaluation & calibration

- **Objective:** Generation-quality metrics with calibrated, versioned judges.
- **Scope:** MET-G-001..006, 009, 010, 012, 013; MET-R-006, 009; diversity/stability/robustness protocols (MET-S-006..009); judge calibration with human labels; security regression suite (prompt injection) gate; trade-off analysis.
- **Explicitly out of scope:** Synthetic generation at scale.
- **Dependencies:** M4.1; authorization for judge model usage (paid or local)
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Judge adapters (local default)
- **Contract changes:** —
- **Database migration implications:** —
- **UI dependencies:** WF-018, WF-022 (basic)
- **Security requirements:** Injection suite gate
- **Evaluation requirements:** This milestone
- **Testing requirements:** Judge calibration tests
- **Functional requirement allocations:** FR-REVAL-002, FR-GEVAL-001, FR-GEVAL-002, FR-GEVAL-005, FR-GEVAL-007, FR-GEVAL-008, FR-OBS-003, FR-OBS-004, FR-EXP-010, FR-EXP-012, FR-EXP-014, FR-CE-007
- **Non-functional requirement allocations:** NFR-SEC-005
- **Findings addressed:** —
- **Wireframes first needed:** WF-022
- **Acceptance criteria:** AC-M4.2-01 Judge-human κ ≥ approved threshold per judged metric; AC-M4.2-02 Repeated-run variance reported; AC-M4.2-03 Security gate active in CI
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization; paid judge usage authorized explicitly or local judge used
- **Deliverables:** Judged metrics, calibration report

### M5 — Synthetic Query Generation

- **Objective:** Grow and validate datasets (golden + holdout) from the existing synthetic assets.
- **Scope:** FR-SYN-002..014: generation with manifests, taxonomy coverage, adversarial cases, span annotations, annotation workflow, golden/holdout, contamination checks; human evaluation workflow.
- **Explicitly out of scope:** Graph-based question generation (M11).
- **Dependencies:** M4.1
- **Existing functionality to preserve:** Existing 12 questions as dataset v1 items (ids preserved)
- **Architecture dependencies:** Dataset store; annotation tool
- **Contract changes:** Dataset API
- **Database migration implications:** Dataset tables
- **UI dependencies:** WF-016, WF-017
- **Security requirements:** Holdout access control
- **Evaluation requirements:** Dataset quality metrics; κ
- **Testing requirements:** Schema validation tests
- **Functional requirement allocations:** FR-SYN-002, FR-SYN-003, FR-SYN-005, FR-SYN-006, FR-SYN-007, FR-SYN-008, FR-SYN-009, FR-SYN-011, FR-SYN-012, FR-SYN-013, FR-SYN-014, FR-GEVAL-006
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** WF-016, WF-017
- **Acceptance criteria:** AC-M5-01 Each taxonomy category ≥ approved count; AC-M5-02 Holdout inaccessible to experiment jobs (test); AC-M5-03 κ reported per annotation batch
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization; golden dataset approval
- **Deliverables:** Dataset v2 golden + holdout

### M6 — Advanced Chunking & Document Processing (umbrella)

- **Objective:** —
- **Scope:** M6.1–M6.3
- **Explicitly out of scope:** —
- **Dependencies:** M5, M3.2
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** —
- **Contract changes:** —
- **Database migration implications:** —
- **UI dependencies:** —
- **Security requirements:** —
- **Evaluation requirements:** —
- **Testing requirements:** —
- **Functional requirement allocations:** —
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** —
- **Acceptance criteria:** All M6.x AC PASS
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** —
- **Roadmap change (proposed):** Split into M6.1/M6.2/M6.3 (proposed).

### M6.1 — Knowledge bases & document lifecycle

- **Objective:** KB/collection model, upload API, versioning, deletion, reprocessing, lineage.
- **Scope:** FR-KB-001..003, 009, 012..015, 017, 018; NFR-CON-001.
- **Explicitly out of scope:** OCR/tables.
- **Dependencies:** M3.2
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids; folder ingestion
- **Architecture dependencies:** Object storage (S3-compatible) for originals (HD-12)
- **Contract changes:** Upload/job/document APIs
- **Database migration implications:** document_version, collection tables; migrate existing documents to v1
- **UI dependencies:** WF-003, WF-004, WF-005
- **Security requirements:** Authorization on all new endpoints; upload limits
- **Evaluation requirements:** Regression suite on baseline
- **Testing requirements:** Integration + authorization tests
- **Functional requirement allocations:** FR-KB-001, FR-KB-002, FR-KB-003, FR-KB-009, FR-KB-012, FR-KB-013, FR-KB-014, FR-KB-015, FR-KB-017, FR-KB-018
- **Non-functional requirement allocations:** NFR-CON-001
- **Findings addressed:** —
- **Wireframes first needed:** WF-003, WF-004, WF-005
- **Acceptance criteria:** AC-M6.1-01 Versioning, deletion and reprocess integration tests; AC-M6.1-02 0 orphans in consistency job; AC-M6.1-03 Baseline metrics not regressed beyond threshold
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Lifecycle services, UI screens

### M6.2 — Advanced chunking strategies

- **Objective:** Selectable, versioned chunking strategies with comparison.
- **Scope:** FR-CHK-001, 003..012.
- **Explicitly out of scope:** Embedding changes.
- **Dependencies:** M6.1, M4.1
- **Existing functionality to preserve:** Existing streaming chunker kept as `streaming-fixed-v1` profile
- **Architecture dependencies:** Chunking SPI
- **Contract changes:** —
- **Database migration implications:** chunking_profile table; chunk hierarchy columns
- **UI dependencies:** WF-006
- **Security requirements:** —
- **Evaluation requirements:** Chunking comparison report (span-level)
- **Testing requirements:** Property tests per strategy
- **Functional requirement allocations:** FR-CHK-001, FR-CHK-003, FR-CHK-004, FR-CHK-005, FR-CHK-006, FR-CHK-007, FR-CHK-008, FR-CHK-009, FR-CHK-010, FR-CHK-011, FR-CHK-012, FR-EXP-007
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** WF-006
- **Acceptance criteria:** AC-M6.2-01 ≥ 4 strategies selectable via profile; AC-M6.2-02 Comparison report with CIs
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Strategies + report

### M6.3 — Extended extraction (HTML, OCR, tables, large files)

- **Objective:** Broader format coverage and memory-safe parsing.
- **Scope:** FR-KB-006..008; PERF-003; parser isolation.
- **Explicitly out of scope:** Multimodal RAG.
- **Dependencies:** M6.1
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** OCR engine (local Tesseract) container
- **Contract changes:** —
- **Database migration implications:** Table metadata
- **UI dependencies:** WF-004, WF-005
- **Security requirements:** Parser sandboxing
- **Evaluation requirements:** Extraction quality metrics
- **Testing requirements:** Golden-file tests
- **Functional requirement allocations:** FR-KB-006, FR-KB-007, FR-KB-008
- **Non-functional requirement allocations:** NFR-RES-001
- **Findings addressed:** PERF-003
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M6.3-01 OCR CER ≤ approved; AC-M6.3-02 Heap bound for large XLSX
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Extractors

### M7 — Embedding & Vector Optimization

- **Objective:** Provider-independent embeddings, profiles, re-embedding and index optimization.
- **Scope:** FR-EMB-001..003, 005, 007..011, 013, 014; FR-MDL-001, 003..007, 012; FR-ADM-003; PERF-001.
- **Explicitly out of scope:** Fine-tuning.
- **Dependencies:** M6.2, M4.1
- **Existing functionality to preserve:** Gemini profile `gemini-embedding-001@3072`
- **Architecture dependencies:** Adapter SPI; Ollama in compose
- **Contract changes:** —
- **Database migration implications:** Profile-scoped vector tables/indexes; blue/green
- **UI dependencies:** WF-007, WF-008, WF-024
- **Security requirements:** Credential references only
- **Evaluation requirements:** Embedding comparison; ANN recall gate
- **Testing requirements:** Adapter contract tests
- **Functional requirement allocations:** FR-EMB-001, FR-EMB-002, FR-EMB-003, FR-EMB-005, FR-EMB-007, FR-EMB-008, FR-EMB-009, FR-EMB-011, FR-EMB-013, FR-EMB-014, FR-MDL-001, FR-MDL-003, FR-MDL-004, FR-MDL-005, FR-MDL-006, FR-MDL-007, FR-MDL-012, FR-REVAL-005, FR-OBS-006, FR-OBS-008, FR-EXP-008, FR-ADM-003
- **Non-functional requirement allocations:** NFR-PERF-001, NFR-PERF-003, NFR-SCL-001, NFR-EXT-001, NFR-PIND-001
- **Findings addressed:** PERF-001
- **Wireframes first needed:** WF-007, WF-008, WF-024
- **Acceptance criteria:** AC-M7-01 Local-only profile end-to-end with 0 cloud calls; AC-M7-02 Blue/green switch + rollback drill; AC-M7-03 ANN recall ≥ approved
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization; re-embedding cost authorization
- **Deliverables:** Adapters, profiles, index tooling

### M8 — Sparse & Hybrid Search

- **Objective:** Lexical and hybrid retrieval.
- **Scope:** FR-RET-004..006, 009; FR-QRY-009, 010.
- **Explicitly out of scope:** OpenSearch unless HD-10 requires.
- **Dependencies:** M7
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** PostgreSQL FTS/BM25 extension per HD-10
- **Contract changes:** Strategy configs
- **Database migration implications:** tsvector columns/indexes
- **UI dependencies:** WF-012
- **Security requirements:** Filter injection tests
- **Evaluation requirements:** Hybrid vs dense vs sparse with CIs
- **Testing requirements:** Ranking fixtures
- **Functional requirement allocations:** FR-RET-004, FR-RET-005, FR-RET-006, FR-RET-009, FR-QRY-009, FR-QRY-010
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M8-01 BM25 matches reference on fixtures; AC-M8-02 Evaluation report with CIs
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Strategies

### M9 — Reranking & Query Optimization

- **Objective:** Query transformations, reranking and context optimization.
- **Scope:** FR-QRY-001..007, 011..013; FR-RET-007, 008; FR-CHAT-004, 006; FR-EXP-005, 006, 009.
- **Explicitly out of scope:** Adaptive routing.
- **Dependencies:** M8, M6.2
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Reranker service (Python, local cross-encoder) per HD-09
- **Contract changes:** Pipeline stage configs
- **Database migration implications:** —
- **UI dependencies:** WF-012, WF-013 (read-only), WF-015
- **Security requirements:** Cost budgets for LLM stages
- **Evaluation requirements:** Ablations per stage
- **Testing requirements:** Stage contract tests
- **Functional requirement allocations:** FR-RET-007, FR-RET-008, FR-QRY-001, FR-QRY-002, FR-QRY-003, FR-QRY-004, FR-QRY-005, FR-QRY-006, FR-QRY-007, FR-QRY-011, FR-QRY-012, FR-QRY-013, FR-CHAT-004, FR-CHAT-006, FR-EXP-005, FR-EXP-006, FR-EXP-009
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M9-01 Each stage toggleable and evaluated; AC-M9-02 Latency/cost within budgets
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Stages + reports

### M10 — Knowledge Graph Construction (umbrella)

- **Objective:** —
- **Scope:** M10.1/M10.2
- **Explicitly out of scope:** —
- **Dependencies:** M6.1, M4
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** —
- **Contract changes:** —
- **Database migration implications:** —
- **UI dependencies:** —
- **Security requirements:** —
- **Evaluation requirements:** —
- **Testing requirements:** —
- **Functional requirement allocations:** —
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** —
- **Acceptance criteria:** All M10.x AC PASS
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** —
- **Roadmap change (proposed):** Split (proposed).

### M10.1 — Graph infrastructure & extraction

- **Objective:** Graph store and provenance-linked extraction.
- **Scope:** FR-KG-001..003, 007, 014.
- **Explicitly out of scope:** Global search.
- **Dependencies:** M6.1; HD-17 graph-store ADR approved before any M10.1 implementation
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Neo4j (proposed) + extraction workers
- **Contract changes:** Graph APIs
- **Database migration implications:** Graph store schema; provenance keys to document_version
- **UI dependencies:** WF-009, WF-010
- **Security requirements:** Read-only graph access for queries
- **Evaluation requirements:** Extraction P/R/F1 vs gold
- **Testing requirements:** Extraction fixtures
- **Functional requirement allocations:** FR-KG-001, FR-KG-002, FR-KG-003, FR-KG-007, FR-KG-014
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** WF-009, WF-010
- **Acceptance criteria:** AC-M10.1-01 100% facts with provenance; AC-M10.1-02 Extraction metrics reported
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization; extraction model cost authorization
- **Deliverables:** Graph pipeline
- **Reconciliation (M0 baseline step 1, approved HD-15):** Graph-store architecture decision (ADR from a comparative spike) is required before M10.1 implementation (M-3).

### M10.2 — Ontology, resolution, versioning & consistency

- **Objective:** Trustworthy, versioned graph.
- **Scope:** FR-KG-004..006, 008, 009, 016; FR-GREVAL-004.
- **Explicitly out of scope:** —
- **Dependencies:** M10.1
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Ontology registry
- **Contract changes:** —
- **Database migration implications:** Graph versions
- **UI dependencies:** WF-011
- **Security requirements:** —
- **Evaluation requirements:** ER accuracy, consistency metrics
- **Testing requirements:** Seeded-violation tests
- **Functional requirement allocations:** FR-KG-004, FR-KG-005, FR-KG-006, FR-KG-008, FR-KG-009, FR-KG-016, FR-GREVAL-004
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** WF-011
- **Acceptance criteria:** AC-M10.2-01 Consistency report per build; AC-M10.2-02 Incremental update removes sole-provenance facts
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Ontology + checks

### M11 — Graph RAG & Graph Evaluation

- **Objective:** Local/global/multi-hop graph retrieval with graph evaluation.
- **Scope:** FR-RET-010..012; FR-KG-010, 011, 013; FR-GREVAL-001..003, 005; FR-SYN-004.
- **Explicitly out of scope:** Hybrid fusion (M12).
- **Dependencies:** M10.2, M5
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Community detection jobs
- **Contract changes:** Graph strategy configs
- **Database migration implications:** Community tables
- **UI dependencies:** WF-009, WF-019
- **Security requirements:** Safe text-to-Cypher adversarial suite
- **Evaluation requirements:** Graph metrics MET-K-*
- **Testing requirements:** Graph fixtures
- **Functional requirement allocations:** FR-RET-010, FR-RET-011, FR-RET-012, FR-KG-010, FR-KG-011, FR-KG-013, FR-SYN-004, FR-GREVAL-001, FR-GREVAL-002, FR-GREVAL-003, FR-GREVAL-005
- **Non-functional requirement allocations:** NFR-SEC-006
- **Findings addressed:** —
- **Wireframes first needed:** WF-019
- **Acceptance criteria:** AC-M11-01 Graph strategies evaluated with CIs; AC-M11-02 0 write executions via text-to-Cypher
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Graph RAG + evaluation
- **Roadmap change (proposed):** Consider splitting M11.1 (retrieval) / M11.2 (evaluation) if graph gold creation is slow.

### M12 — Hybrid Graph Vector Search

- **Objective:** Fuse graph, vector and lexical evidence.
- **Scope:** FR-RET-013, 014; FR-KG-012, 015.
- **Explicitly out of scope:** —
- **Dependencies:** M11, M8
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Fusion stage
- **Contract changes:** Strategy configs
- **Database migration implications:** —
- **UI dependencies:** WF-012, WF-009
- **Security requirements:** —
- **Evaluation requirements:** Hybrid vs components
- **Testing requirements:** Fusion fixtures
- **Functional requirement allocations:** FR-RET-013, FR-RET-014, FR-KG-012, FR-KG-015
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M12-01 Hybrid graph-vector evaluated vs components
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Hybrid strategies

### M13 — Adaptive & Corrective RAG

- **Objective:** Routing and corrective loops with bounds.
- **Scope:** FR-RET-015, 016; FR-QRY-008, 015; FR-CHAT-007, 011.
- **Explicitly out of scope:** Agents.
- **Dependencies:** M9, M12 (optional)
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Router + policy engine
- **Contract changes:** Pipeline configs
- **Database migration implications:** —
- **UI dependencies:** WF-013
- **Security requirements:** Loop/budget bounds
- **Evaluation requirements:** Router accuracy; quality/cost vs fixed
- **Testing requirements:** Bound tests
- **Functional requirement allocations:** FR-RET-015, FR-RET-016, FR-QRY-008, FR-QRY-015, FR-CHAT-007, FR-CHAT-011
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** WF-013
- **Acceptance criteria:** AC-M13-01 Bounds enforced; AC-M13-02 Quality/cost trade-off reported
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Adaptive/corrective pipelines

### M14 — Self-reflective & Agentic RAG

- **Objective:** Self-critique and bounded agentic orchestration.
- **Scope:** FR-RET-017, 018; FR-CHAT-013.
- **Explicitly out of scope:** Unbounded autonomy.
- **Dependencies:** M13
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Agent runtime (bounded)
- **Contract changes:** —
- **Database migration implications:** —
- **UI dependencies:** WF-013, WF-025
- **Security requirements:** Tool allow-lists; limits
- **Evaluation requirements:** Faithfulness delta vs cost
- **Testing requirements:** Limit tests
- **Functional requirement allocations:** FR-RET-017, FR-RET-018, FR-CHAT-013
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M14-01 Limits enforced; AC-M14-02 Every step traced
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Agentic pipelines
- **Roadmap change (proposed):** Consider M14.1 self-reflective / M14.2 agentic (proposed if scope grows).

### M15 — Model Lifecycle & Fine-tuning

- **Objective:** Lifecycle for models/prompts/indexes; optional fine-tuning.
- **Scope:** FR-MDL-015, 016; FR-EMB-012.
- **Explicitly out of scope:** Fine-tuning unless justified by evidence (HD-13).
- **Dependencies:** M7, M4.2
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** MLflow only if fine-tuning approved
- **Contract changes:** —
- **Database migration implications:** Registry extensions
- **UI dependencies:** WF-023, WF-024
- **Security requirements:** Training-data governance
- **Evaluation requirements:** Candidate gates
- **Testing requirements:** Promotion/rollback drills
- **Functional requirement allocations:** FR-EMB-012, FR-MDL-015, FR-MDL-016
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M15-01 Promotion blocked without gate + approval; AC-M15-02 Rollback drill
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Lifecycle tooling
- **Roadmap change (proposed):** Fine-tuning made conditional (proposed).
- **Reconciliation (M0 baseline step 1, approved HD-15):** Fine-tuning remains conditional on measurable evidence (M7/M9 results; HD-13 go/no-go before M15).

### M16 — Automated Regression Gates

- **Objective:** Full trigger matrix and policy-driven gates.
- **Scope:** FR-CE-001, 003, 006, 008, 010, 011, 013.
- **Explicitly out of scope:** —
- **Dependencies:** M4, M15
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Gate service
- **Contract changes:** —
- **Database migration implications:** —
- **UI dependencies:** WF-021
- **Security requirements:** Security gates mandatory
- **Evaluation requirements:** All gates
- **Testing requirements:** Trigger tests
- **Functional requirement allocations:** FR-CE-001, FR-CE-003, FR-CE-006, FR-CE-008, FR-CE-010, FR-CE-011, FR-CE-013
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** WF-021
- **Acceptance criteria:** AC-M16-01 Each trigger type exercised; AC-M16-02 Promotion impossible without approval
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Gate policies
- **Roadmap change (proposed):** Builds on regression checks started in M4.1 (no longer first introduction).

### M17 — Observability & Continuous Improvement

- **Objective:** Advanced observability, feedback and improvement loops.
- **Scope:** FR-CE-014..017; FR-EXP-004.
- **Explicitly out of scope:** —
- **Dependencies:** M16
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Langfuse (self-hosted) per HD-14
- **Contract changes:** Feedback API
- **Database migration implications:** Feedback tables
- **UI dependencies:** WF-025, WF-026, WF-027
- **Security requirements:** PII in feedback
- **Evaluation requirements:** Online metrics
- **Testing requirements:** —
- **Functional requirement allocations:** FR-EXP-004, FR-CE-014, FR-CE-015, FR-CE-016, FR-CE-017
- **Non-functional requirement allocations:** —
- **Findings addressed:** —
- **Wireframes first needed:** WF-027
- **Acceptance criteria:** AC-M17-01 Alerts fire on injected breach; AC-M17-02 Feedback→dataset workflow exercised
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Dashboards, workflows
- **Roadmap change (proposed):** Builds on M3.1 baseline instrumentation.

### M18 — Security & Production Hardening

- **Objective:** Production-grade security and operations.
- **Scope:** NFR-SEC/AUD/BCK/RET/SCL; FR-ADM-004; pen test; Helm charts.
- **Explicitly out of scope:** —
- **Dependencies:** M17
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Kubernetes/Helm
- **Contract changes:** —
- **Database migration implications:** —
- **UI dependencies:** WF-028
- **Security requirements:** Pen test, threat model refresh
- **Evaluation requirements:** Security regression gates
- **Testing requirements:** DR/restore drills
- **Functional requirement allocations:** FR-ADM-004
- **Non-functional requirement allocations:** NFR-SCL-002, NFR-AUD-001, NFR-RET-001, NFR-BCK-001, NFR-PORT-001
- **Findings addressed:** —
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M18-01 Pen test High findings closed; AC-M18-02 Restore drill meets RPO/RTO
- **Human approval gates:** Human approval of milestone review package; no merge without passing CI; no paid provider calls without explicit authorization
- **Deliverables:** Hardened deployment
- **Roadmap change (proposed):** Comprehensive policies only; boundaries introduced earlier (M1.4, M3.2).

### M19 — Production Deployment & Acceptance

- **Objective:** Controlled production release.
- **Scope:** Canary (FR-CE-012), acceptance testing, runbooks.
- **Explicitly out of scope:** —
- **Dependencies:** M18
- **Existing functionality to preserve:** Basic and Enhanced Vector RAG behaviour (as benchmark strategies), `/api/rag/v1/*` request/response fields, folder ingestion, Angular chat flow, synthetic-data ids
- **Architecture dependencies:** Production environment
- **Contract changes:** —
- **Database migration implications:** —
- **UI dependencies:** All
- **Security requirements:** Go-live security sign-off
- **Evaluation requirements:** Production acceptance suite
- **Testing requirements:** UAT
- **Functional requirement allocations:** FR-CE-012
- **Non-functional requirement allocations:** NFR-AVL-001, NFR-DR-001
- **Findings addressed:** —
- **Wireframes first needed:** —
- **Acceptance criteria:** AC-M19-01 UAT sign-off; AC-M19-02 Canary + rollback rehearsed
- **Human approval gates:** Explicit human go-live approval
- **Deliverables:** Production release

## Requirements deferred beyond M19

FR-RET-019
