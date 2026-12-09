# AdvancedRAGStudio — Project Vision

> **Status:** M0 deliverable — PROPOSED, pending human review.
> **Baseline assessed:** repository `RAG-w-chunks`, branch `cleanup/blog-prep` @ `cc3a174` plus uncommitted working-tree changes (see [BUILD_AND_TEST_BASELINE.md](../assessment/BUILD_AND_TEST_BASELINE.md)).

## 1. Why this project exists

`RAG-w-chunks` is a working learning implementation of Retrieval-Augmented Generation (RAG) over large documents. It ingests PDF, DOCX, XLSX, TXT and Markdown files from a folder, chunks them in a streaming fashion, embeds them with Gemini `gemini-embedding-001` (3072 dimensions), stores them in PostgreSQL/pgvector, and answers questions through a Spring AI + Gemini 2.5 Flash backend and an Angular chat UI.

AdvancedRAGStudio turns that learning implementation into a **measurable RAG engineering studio**: a place where retrieval strategies (vector, sparse, hybrid, reranked, graph, adaptive, agentic) can be built, compared and promoted with evidence instead of intuition.

## 2. Vision statement

> Every retrieval and generation strategy in AdvancedRAGStudio can be run side by side over the same knowledge base, measured against the same versioned evaluation datasets, explained down to the chunk and graph path that produced each answer, and promoted or rolled back through a governed lifecycle.

## 3. Outcomes

| # | Outcome | Measured by (see [EVALUATION_METRIC_CATALOG.md](../requirements/EVALUATION_METRIC_CATALOG.md)) |
|---|---|---|
| O1 | A **correct, reproducible baseline**: the existing system builds, initializes its database and answers questions deterministically on a clean machine. | M1 acceptance; build/test pass rate; schema-init success |
| O2 | **Measurable retrieval quality**: every strategy produces retrieval metrics (Recall@K, MRR, nDCG) and answer metrics (faithfulness, citation precision) against versioned datasets. | M3–M5 metrics |
| O3 | **Explainable answers**: each answer carries citations, scores, the strategy and the pipeline trace that produced it. | Citation coverage; trace completeness |
| O4 | **Advanced retrieval**: advanced chunking, embedding optimization, hybrid search, reranking, query transformation, Graph RAG, adaptive and agentic RAG — each added behind the strategy registry and evaluated before promotion. | Per-strategy deltas vs baseline |
| O5 | **Continuous evaluation**: regression gates in CI and scheduled evaluation runs catch quality, latency and cost regressions. | Regression gate results |
| O6 | **Governed lifecycle**: models, prompts, indexes and strategies are versioned, promoted and rolled back with recorded evidence. | Lifecycle audit trail |
| O7 | **Safe operation**: authenticated access, cost controls, no secret or sensitive-content leakage. | Security NFRs |

## 4. Principles

1. **Measure before optimizing.** No advanced strategy is promoted without an evaluation delta against the baseline on a versioned dataset.
2. **Preserve what works.** The existing capabilities listed in [EXISTING_CAPABILITY_ASSESSMENT.md](../assessment/EXISTING_CAPABILITY_ASSESSMENT.md) are kept, corrected and wrapped, not rewritten for their own sake.
3. **Fail loudly, not silently.** Technical failures are never reported as "no relevant information" (see DEF-013).
4. **Evidence over claims.** Documentation states only what has been verified; unverified behaviour is labelled as such.
5. **Cost awareness.** Paid model calls are explicit, budgeted and attributable.
6. **Incremental, reviewable milestones.** Each milestone ends in a human review gate.

## 5. Primary users

| Persona | Need |
|---|---|
| RAG engineer / learner | Experiment with strategies and see measurable differences. |
| Knowledge-base owner | Load, version and retire documents; see ingestion status and failures. |
| Evaluator | Build and version datasets, run evaluations, compare runs, calibrate judges. |
| End user (question asker) | Ask questions and get grounded answers with sources. |
| Administrator / operator | Configure models, budgets, access, and monitor health and cost. |

## 6. Non-goals (for the roadmap as proposed)

- Production multi-region deployment and SLAs (out of scope until explicitly approved; see [PROJECT_SCOPE.md](PROJECT_SCOPE.md)).
- Training foundation models. Fine-tuning is conditional (M15, HD-13).
- Replacing PostgreSQL/pgvector without an evaluated reason (HD-10, HD-17).

## 7. Where to read next

- Scope and boundaries: [PROJECT_SCOPE.md](PROJECT_SCOPE.md)
- What exists today: [AS_IS_ARCHITECTURE.md](../architecture/AS_IS_ARCHITECTURE.md)
- What is proposed: [PROPOSED_TARGET_ARCHITECTURE.md](../architecture/PROPOSED_TARGET_ARCHITECTURE.md)
- The plan: [IMPLEMENTATION_ROADMAP.md](../roadmap/IMPLEMENTATION_ROADMAP.md)
