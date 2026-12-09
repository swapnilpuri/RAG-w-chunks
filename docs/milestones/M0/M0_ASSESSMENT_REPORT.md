# M0 Assessment Report — Discovery, Existing Implementation Assessment & Requirements

> **Status:** READY_FOR_HUMAN_REVIEW_WITH_LIMITATIONS. Prepared 2026-12-09. Documentation only; no application code, schema, configuration, dependency or CI changes; no commits.

## 1. Executive summary

`RAG-w-chunks` is a working learning implementation of chunked RAG over large documents: Camel-based folder ingestion (PDF, DOCX, XLSX, TXT, MD), streaming chunking, Gemini 3072-dim embeddings, PostgreSQL/pgvector, a Spring AI query service with basic and adjacent-chunk ("enhanced") retrieval, and an Angular chat UI. The pipelines work when run with mocked models against a disposable database.

It is **not yet a reproducible or measurable baseline**:

- The current working tree **does not compile** (UTF-8 BOMs in two uncommitted Java edits — DEF-001, Critical).
- The database **cannot be initialised** from the repository: the HNSW index on `vector(3072)` exceeds pgvector's 2000-dimension limit, so there is no vector index at all (DEF-002, Critical). A verified fix exists: a `halfvec(3072)` expression index plus exact rerank, without re-embedding.
- Streaming chunking loses the configured overlap in most chunks of large documents (DEF-005).
- Technical failures are reported as "no relevant information" and still trigger a paid LLM call (DEF-013, DEF-014).
- Enhanced retrieval can drop higher-ranked evidence in favour of neighbouring chunks (DEF-015).
- No authentication; debug endpoints expose content; 26 Java artifacts and 57 npm packages have advisories (SEC-001, SEC-002, SEC-004).

49 findings: **2 Critical, 16 High, 23 Medium, 8 Low**; 28 verified at runtime, 21 statically. 40 are allocated to a corrective M1 split into four sub-milestones.

> *Step 1 (approved reconciliation):* 2 Critical, **15 High, 24 Medium**, 8 Low; **29** runtime, **20** static; M1 still 40 (M1.1 7, M1.2 10, M1.3 11, M1.4 12). See [M0_RECONCILIATION_REPORT.md §13](M0_RECONCILIATION_REPORT.md#13-post-acceptance-reconciliation-baseline-step-1).

## 2. Baseline

Branch `cleanup/blog-prep` @ `cc3a174` + uncommitted changes (preserved). Details: [BUILD_AND_TEST_BASELINE.md](../../assessment/BUILD_AND_TEST_BASELINE.md).

| Check | Result |
|---|---|
| Working tree build (JDK 25) | FAIL (DEF-001) |
| HEAD / main build (JDK 25) | PASS (15 / 2 tests) |
| BOM-stripped working tree | PASS (20 tests) |
| JDK 27 | FAIL (DEF-003) |
| Angular build / tests | PASS / FAIL 2 of 2 |
| DB init (repo image) | FAIL (DEF-002) |
| Preview | http://127.0.0.1:4300 (UI only) |

## 3. Capabilities

42 existing capabilities: 15 implemented & verified, 10 implemented not verified, 9 partial, 2 documented only, 5 not implemented, 1 blocked (live answer quality). See [EXISTING_CAPABILITY_ASSESSMENT.md](../../assessment/EXISTING_CAPABILITY_ASSESSMENT.md).

## 4. Requirements and metrics

220 functional requirements across D1–D15 + administration (166 MUST, 47 SHOULD, 7 COULD), 43 non-functional requirements, 51 target capabilities, 58 evaluation metrics, full traceability (finding ↔ requirement ↔ capability ↔ milestone ↔ acceptance criterion), checked automatically (0 consistency errors — `evidence/consistency-check.txt`).

## 5. Architecture recommendation

Keep the Java/Spring/PostgreSQL stack; evolve, don't rewrite. Fix the vector index with halfvec + exact rerank and Flyway; introduce a strategy registry so every pipeline is a versioned, measurable configuration; separate FAILED / ABSTAINED / ANSWERED outcomes; add PostgreSQL FTS before any search cluster; spike Apache AGE vs Neo4j only at M10. See [PROPOSED_TARGET_ARCHITECTURE.md](../../architecture/PROPOSED_TARGET_ARCHITECTURE.md).

## 6. Roadmap

M0–M19 kept; 10 proposed changes (RC-1..RC-10): split M1, M3, M4, M6, M10 into sub-milestones; minimal registry in M3.1; a minimal security boundary pulled into M1.4; fine-tuning conditional; M16/M17 as hardening of gates started earlier. See [IMPLEMENTATION_ROADMAP.md](../../roadmap/IMPLEMENTATION_ROADMAP.md).

## 7. Limitations of this assessment

1. No JDK 21 available; JDK 25 used. *(M0.1: resolved; JDK 21 builds run in an isolated container.)*
2. No live Gemini calls (not authorized): model quality, embedding normalization, latency and cost unverified.
3. Binary-format extraction verified only on the failure path. *(M0.1: success paths verified offline for DOCX/PDF/XLSX/MD.)*
4. PlantUML diagrams not rendered or syntax-checked. *(M0.1: resolved; 2 syntax errors fixed, 10/10 render.)*
5. GitHub Actions workflow not executed.
6. No load or performance tests; the only number (synthetic recall 0.905) is labelled non-representative.
7. Dependency advisories counted, not triaged for exploitability.

## 8. Side effects on the machine (disclosure)

- The first `mvn clean test` ran in the real working tree; it regenerated git-ignored `target/` folders. All later builds used scratch copies.
- Docker Desktop was started; images `ankane/pgvector:latest` and `pgvector/pgvector:pg17` were pulled; all M0 containers and their volumes were removed.
- Maven coordinates (no code, no personal data) were sent to the public OSV.dev API.
- An Angular dev server runs from a scratch copy on 127.0.0.1:4300 for the preview.
- New files exist only under `docs/`.

> **M0.1:** Remote `main` already contains `cleanup/blog-prep` (PR #8, merged 2026-12-09). Corrections and the consolidated decision list are in [M0_RECONCILIATION_REPORT.md](M0_RECONCILIATION_REPORT.md).

## 9. Next step

Human review per [M0_HUMAN_REVIEW.md](M0_HUMAN_REVIEW.md). Decisions HD-01, HD-02, HD-04 (location) and HD-07 are needed before M1.1.
