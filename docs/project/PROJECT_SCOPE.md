# AdvancedRAGStudio — Project Scope

> **Status:** M0 deliverable — PROPOSED, pending human review.

## 1. Repository and baseline

| Item | Value |
|---|---|
| Repository | https://github.com/swapnilpuri/RAG-w-chunks.git |
| Baseline branch (per M0 brief) | `main` @ `252264c` |
| Branch actually checked out and assessed | `cleanup/blog-prep` @ `cc3a174` (11 commits ahead of `main`, equal to `origin/cleanup/blog-prep`) plus uncommitted changes |
| Decision needed | Which state is the M1 starting point (HD-07, [M0_HUMAN_REVIEW.md](../milestones/M0/M0_HUMAN_REVIEW.md)) |
| **M0.1 correction** | Remote `main` is now `e13f165` (PR #8 merge, tree identical to `cc3a174`); the committed part of the baseline is already on `main`. Only the uncommitted changes remain to be landed. See [M0_RECONCILIATION_REPORT.md](../milestones/M0/M0_RECONCILIATION_REPORT.md). |

## 2. In scope (whole programme, M0–M19)

Grouped as in [FUNCTIONAL_REQUIREMENTS.md](../requirements/FUNCTIONAL_REQUIREMENTS.md):

| Domain | Group | Summary |
|---|---|---|
| D1 | FR-KB | Multiple knowledge bases, document versioning by content hash, lifecycle (upload, re-ingest, retire, delete), status and failure visibility; extraction safeguards and formats. |
| D2 | FR-CHK | Correct fixed-size + overlap baseline; recursive, semantic, structure-aware, parent/child, late chunking; chunking experiments. |
| D3 | FR-EMB | Provider abstraction, batching, dimension strategy, index lifecycle, re-embedding. |
| D4 | FR-RET | Strategy registry; vector, sparse, hybrid, graph, adaptive, corrective, agentic retrieval. |
| D5 | FR-QRY | Query transformation, reranking, context building with budgets and deduplication. |
| D6 | FR-KG | Entity/relation extraction, ontology, resolution, graph versioning and consistency. |
| D7 | FR-MDL | Model and prompt registry, versioning, promotion, rollback, conditional fine-tuning. |
| D8 | FR-CHAT | Grounded chat, citations, abstention vs error, streaming, conversation context. |
| D9 | FR-SYN | Synthetic query and dataset generation with provenance and review. |
| D10 | FR-REVAL | Retrieval evaluation (Recall@K, MRR, nDCG …). |
| D11 | FR-GEVAL | Post-retrieval and generation evaluation (faithfulness, citation quality, judges). |
| D12 | FR-GREVAL | Graph RAG evaluation. |
| D13 | FR-OBS | System evaluation, traces, latency, token and cost accounting. |
| D14 | FR-EXP | Experiment management and comparison. |
| D15 | FR-CE | Continuous evaluation and automated regression detection. |
| — | FR-ADM | Administration and identity (users, roles, budgets, audit). |

UI scope follows [PROPOSED_WIREFRAME_REGISTER.md](../design/PROPOSED_WIREFRAME_REGISTER.md); non-functional scope follows [NON_FUNCTIONAL_REQUIREMENTS.md](../requirements/NON_FUNCTIONAL_REQUIREMENTS.md).

## 3. In scope for M0 (this deliverable)

Discovery, verification, findings, requirements, architecture, roadmap reconciliation, M1 plan. **Documentation only** — no application code, schema, configuration, dependency or CI changes.

## 4. Explicitly out of scope (until separately approved)

- Production deployment, multi-region operation, formal SLAs.
- Paid model calls without authorization (HD-16).
- Changing the vector database product before evaluation (HD-10/HD-17).
- Training base models; fine-tuning is conditional (HD-13).
- Redistribution of third-party documents currently in `knowledgebase/` (HD-03).

## 5. Constraints

| ID | Constraint |
|---|---|
| CON-01 | Java (JDK 21 target per POM; JDK 25 used in M0 verification; JDK 27 fails — DEF-003). |
| CON-02 | Spring Boot 3.5.x, Spring AI (currently milestone 1.1.0-M3 — SEC-004), Apache Camel 4.x. |
| CON-03 | PostgreSQL + pgvector; indexed vector types limited to 2000 dimensions for `vector`, 4000 for `halfvec` (DEF-002). |
| CON-04 | Gemini embedding and chat models are paid external services. |
| CON-05 | Angular 20 frontend. |
| CON-06 | Single developer / learning project: milestones must be small enough to review. |

## 6. Assumptions

| ID | Assumption | Validated? |
|---|---|---|
| AS-01 | Gemini embeddings are unit-normalized, so negative inner product ranks like cosine. | Not verified with live calls (blocked, HD-16). Documented risk in DEF-017. |
| AS-02 | The synthetic corpus in `synthetic-data/` may be used as the first evaluation dataset. | Content reviewed; BOMs present (DEF-020). |
| AS-03 | Local Docker is available for development databases. | Verified on the M0 machine. |
| AS-04 | The project remains open source on GitHub. | Assumed; drives SEC-007. |

## 7. Success criteria for the programme

See [MILESTONE_ACCEPTANCE_MATRIX.md](../roadmap/MILESTONE_ACCEPTANCE_MATRIX.md) per milestone and the outcomes in [PROJECT_VISION.md](PROJECT_VISION.md).
