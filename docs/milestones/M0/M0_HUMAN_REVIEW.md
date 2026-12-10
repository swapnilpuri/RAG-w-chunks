# M0 Human Review

> **M0.1:** The consolidated decision table, with recommended approval wording and gating, is in [M0_RECONCILIATION_REPORT.md](M0_RECONCILIATION_REPORT.md) §3. The table below is the original M0 version.

> **Status (2026-12-09, final):** M0/M0.1 **CONDITIONALLY_CLOSED**. All five §5 gates are done; the owner's final gate-5 acknowledgment is recorded in §4.3. The closure record (PR #11) was reviewed at `afe57f27da1dff6973e1779191afd16664064c5e` and merged as `1187851884546f312e4712574e4be4e9be4c3f6f`. The conditions carried forward (all 49 findings at their approved milestones, deferred decisions, limitations) stay open. **M1.1 starting baseline:** `main` @ `1187851`. *(Recorded in the M1.1-A documentation update, [docs/milestones/M1.1](../M1.1/README.md); no standalone M0 closure PR.)*
>
> *Previous status (superseded):* M0 and M0.1 **conditionally accepted** (record in §4) and **conditionally closed**: §5 gates 1–4 are done. Not finally closed: that needs the owner's record under §5 gate 5. Nothing in M1 starts before separate authorisation.
>
> *Original M0 status (superseded):* Awaiting human review. M0 is **not** accepted until a reviewer records a decision below. Nothing in M1 starts before approval.

## 1. How to review (suggested order, ~1–2 hours)

1. [M0_ASSESSMENT_REPORT.md](M0_ASSESSMENT_REPORT.md) — summary and overall status.
2. [FINDINGS_REGISTER.md](../../assessment/FINDINGS_REGISTER.md) — the 2 Critical and 16 High findings (15 High after the approved TEST-001 reclassification).
3. [M1_CORRECTIVE_IMPLEMENTATION_PLAN.md](M1_CORRECTIVE_IMPLEMENTATION_PLAN.md).
4. Decisions in §2 below.
5. [IMPLEMENTATION_ROADMAP.md](../../roadmap/IMPLEMENTATION_ROADMAP.md) — roadmap changes RC-1..RC-10.
6. Spot-check requirements ([FUNCTIONAL_REQUIREMENTS.md](../../requirements/FUNCTIONAL_REQUIREMENTS.md), [NON_FUNCTIONAL_REQUIREMENTS.md](../../requirements/NON_FUNCTIONAL_REQUIREMENTS.md)).
7. [M0_ACCEPTANCE_CHECKLIST.md](M0_ACCEPTANCE_CHECKLIST.md).

## 2. Decisions required

Decisions marked **before M1.1** block the start of M1.

| ID | Decision | Options | Recommendation | Needed by |
|---|---|---|---|---|
| HD-01 | Vector index strategy for 3072-dim embeddings (DEF-002) | (a) exact search only; (b) keep `vector(3072)` + halfvec(3072) expression HNSW + exact rerank; (c) reduce to 1536/768 dims and re-embed; (d) binary quantization + rerank | **(b)**, with pinned pgvector ≥ 0.8 (1.0.0 verified) and Flyway; (c)/(d) as M7 experiments | **Before M1.1** |
| HD-02 | Supported JDK | 21 LTS (current POM target) / 25 LTS | Pin **21** for M1 (matches POM and CI), evaluate 25 in M2; enforce range either way | **Before M1.1** |
| HD-03 | Third-party PDFs/cheat sheets in `knowledgebase/` | keep / remove from repo and history / replace with project-owned samples | Remove from the tracked tree, keep locally (git-ignored); use synthetic corpus for tests | Before M1.4 |
| HD-04 | Schema ownership and shared code | ingestion module owns Flyway / new `rag-core` module | Flyway in ingestion for M1.1; extract `rag-core` in M2 | Before M1.1 (location) |
| HD-05 | Duplicate / re-upload policy | reject by filename (today) / skip identical hash, version on changed hash / replace | Skip identical hash (0 provider calls); different hash with same name = new version (retain old until M6.1) | Before M1.2 |
| HD-06 | API behaviour changes in M1 | e.g. 503 on failure instead of 200; no LLM call on no-evidence; GET without query → 400; new response fields | Accept all; keep existing fields and `POST {query}` compatible | Before M1.3 |
| HD-07 | Landing uncommitted work / base branch | base M1 on `main` / on `cleanup/blog-prep` / commit working tree first | Author commits (or discards) the working-tree changes on `cleanup/blog-prep`, merges to `main`, M1 branches from `main` | **Before M1.1** |
| HD-08 | Dependency upgrades | patch-only / minor within lines / Spring AI GA | Upgrade within Spring Boot 3.5.x, Spring AI to GA, Camel 4.x LTS, Angular 20 patch | Before M1.4 |
| HD-09 | Evaluation runtime | Java only / Java + Python worker | Java for deterministic metrics (M4.1); decide Python at M4.2 | Before M4.1 |
| HD-10 | Sparse search technology | PostgreSQL FTS / BM25 extension / OpenSearch | PostgreSQL FTS first, evaluate | Before M8 |
| HD-11 | Identity | API key only / Keycloak OIDC / other IdP | API key in M1.4, Keycloak in M3.2 | Before M3.2 |
| HD-12 | Object storage | local FS / MinIO/S3 | Local FS until needed | Before M6.1 |
| HD-13 | Fine-tuning in scope? | yes / conditional / no | Conditional on M7/M9 evidence | Before M15 |
| HD-14 | Tracing backend | Langfuse / Jaeger/Tempo / none | OTEL instrumentation; backend chosen at M3.1 | Before M3.1 |
| HD-15 | Roadmap changes RC-1..RC-10 (sub-milestones, security pulled forward) | accept / modify / reject each | Accept | With M0 approval |
| HD-16 | Authorization and budget for paid model calls (live verification, evaluation) | none / bounded budget per milestone | Bounded budget for a small live verification in M1.3 (embedding norms, one end-to-end answer) | Before M1.3 |
| HD-17 | Graph store | Apache AGE / Neo4j | Spike both in M10.1 | Before M10.1 |

## 3. Questions for the reviewer

1. Is `cleanup/blog-prep` (not `main`) the intended baseline? The M0 brief named `main`; the checked-out branch is 11 commits ahead. *(M0.1: superseded. PR #8 merged these 11 commits into `main` on 2026-12-09; see [M0_RECONCILIATION_REPORT.md](M0_RECONCILIATION_REPORT.md) §2.)*
2. Should the untracked tests in `document-streaming-ingestion-service/src/test/.../processor/` be kept? They pass on the BOM-stripped tree.
3. Is this repository going to stay public (affects SEC-007, HD-03)?
4. Is the M0–M19 scope still the goal, or should M13–M19 be marked optional now?

## 4. Review record

| Field | Value |
|---|---|
| Reviewer | Repository owner |
| Date | 2026-12-09 |
| Decision | ☑ **Conditional acceptance** of M0 and M0.1, based on the reported evidence and documented limitations. Final closure depends on baseline reconciliation, documentation publication, independent review and post-merge verification. |
| HD decisions recorded | **Approved:** HD-01, HD-02, HD-04, HD-07, HD-15, ND-1, ND-2, ND-3 (approved wording in the table below). **Deferred to their gates (unresolved; not decided by this record):** HD-03 (before M1.4), HD-05 (before M1.2), HD-06 / HD-08 / HD-16 (before M1.3), HD-11a (before M1.4), HD-14 (M3.1), HD-11b (M3.2), HD-09 (M4.1), HD-12 (M6.1), HD-10 (M8), HD-17 (ADR before M10.1 implementation), HD-13 (go/no-go before M15). *Earlier wording of this field listed ND-2 as deferred; ND-2 was decided on 2026-12-09 (below).* |
| Conditions | (1) Preserve existing 3072-dim embeddings. Implement halfvec HNSW candidate retrieval with exact full-precision **cosine** reranking. Validate ANN recall, performance and migration safety in M1.1. (2) Java 21 is the supported build, test and runtime baseline. (3) Centralised Flyway migrations with explicit database adoption, schema validation, backup and recovery procedures. (4) **ND-3:** preserve the legacy PostgreSQL volume and all existing data. No deletion, modification, migration or re-embedding of legacy data without later approval. (5) Authoritative Git baseline established only through reviewed PRs. (6) BOM removal authorised for `EmbeddingConfig.java` and `DocumentIngestionRoute.java` only. (7) Safe test execution established before baseline verification. (8) Roadmap changes approved, including early security corrections, minimum observability in M1.4, measurable baseline evaluation in M3, and a graph-store ADR before M10.1. (9) All 49 findings preserved; their classifications, acceptance criteria and allocations to be reconciled. (10) `BLOG.md` and existing knowledge-base files stay local and are not published. |
| Requested changes | None beyond the conditions above. |
| Authorization to commit `docs/` (separate decision) | ☑ Yes: a separate, sanitised documentation **draft** PR, only after the human-authorised merge of the baseline PR. No automatic merges, paid model calls, database changes, deployment or M1 implementation. |
| Baseline PR | [#9](https://github.com/swapnilpuri/RAG-w-chunks/pull/9): `baseline/wt-text-md-support` on base `e13f1653365f9903e0e47b84ea81586a8ddd754e`. Used as the baseline reconciliation PR (the branch name differs from the preferred `fix/m0-baseline-reconciliation`; a duplicate PR was not opened). Step-1 head `54813aaf15b69173b9b57b73a95dd9d5fc37b203`. After independent review (CHANGES_REQUIRED, DEF-012 DOCX leak), the corrected head was `a7b94757423e85e14180fd44dc1126fc97ec37ea`, re-reviewed **APPROVED_FOR_MANUAL_MERGE_WITH_LIMITATIONS**. **Merged manually by the owner** 2026-12-09T18:27:38Z as `1d368d2be4114fdf94fb8d9ae44f7bc601f85506` (tree `b5eff11166ff431c7a43ba9c4b0ac25674e69950`, identical to the approved head). Post-merge verification: [M0_RECONCILIATION_REPORT.md §14](M0_RECONCILIATION_REPORT.md#14-post-merge-verification-and-documentation-publication). |

### 4.1 Approved decisions (recorded wording, 2026-12-09)

| ID | Decision | Implementation |
|---|---|---|
| HD-01 | Preserve the 3072-dimensional embeddings. Approximate candidate retrieval through a `halfvec(3072)` HNSW expression index, with exact full-precision **cosine** reranking of the candidates. Configurable candidate count and `hnsw.ef_search` (`ef_search` ≥ candidates); exact search kept as the reference path and benchmarked (recall@k of ANN+rerank vs exact); migration validated. | M1.1 |
| HD-02 | Java 21 is the supported build, test and runtime baseline. The future Maven Enforcer `requireJavaVersion` range is **`[21,22)`**, not `[21,26)` (21–25) as proposed in M0.1 §3.2/§4. | M1.1 (permanent enforcement) |
| HD-04 | Centralised, independently executable Flyway `database-migrations` module with one authoritative schema owner. Existing databases are adopted explicitly, and only after validation (conformance check) and backup. | M1.1 |
| HD-07 | Existing user changes are reconciled through a reviewed baseline pull request (PR #9). | Baseline |
| HD-15 | Reconciled roadmap and M1 allocations accepted, with these modifications: security and test-isolation corrections in M1.1; minimal CI in M1.1; permanent Java 21 enforcement in M1.1; database adoption and legacy schema assessment in M1.1; Spring Boot and Spring AI upgrades at the beginning of M1.3, subject to risk-based earlier vulnerability remediation; mandatory minimum health and operational metrics in M1.4; reproducible retrieval and generation baseline measurements in M3; general-purpose evaluation framework in M4; graph-store architecture decision before M10.1; fine-tuning stays conditional on measurable evidence. | Roadmap, registers |
| ND-1 | Removal of the leading UTF-8 BOM from `EmbeddingConfig.java` and `DocumentIngestionRoute.java` only. | Baseline PR #9 |
| ND-2 | `BLOG.md` stays local and is excluded from publication. | — |
| ND-3 | Preserve the existing PostgreSQL volume `document-streaming-ingestion-service_postgres_data`, all database contents and existing embeddings. | All milestones |

None of these architectural decisions is implemented in the baseline step, except the ND-1 BOM removal.

## 5. Gates before M0 is finally closed

M0 is **not** marked finally closed. Required, in order:

1. Independent review of baseline PR #9. **Done:** CHANGES_REQUIRED (DEF-012 DOCX leak), fixed in `a7b9475`, re-review APPROVED_FOR_MANUAL_MERGE_WITH_LIMITATIONS.
2. Human-authorised merge of PR #9 (no automatic merge). **Done:** merged manually by the owner as `1d368d2`.
3. Post-merge verification: record the merge SHA as the M1 baseline, and re-run the isolated JDK 21 reactor build on the merge commit. **Done (Claude-executed; awaits independent review):** baseline `1d368d2`, tree identical to the approved head; post-merge CI SUCCESS (demorag only); isolated JDK 21 `clean verify` PASS with demorag 1 + ingestion 29 = **30** tests, 0 failures, errors or skips. *The expectation originally written here (ingestion 19) predates DEF-012, which added 10 tests. The corrective handoff's "29 total" was a reporting error; see [M0_RECONCILIATION_REPORT.md §14.5](M0_RECONCILIATION_REPORT.md).*
4. Documentation-only draft PR from the updated `main`, with the sanitised `docs/` and the reviewed evidence logs force-added. Then its review and human-authorised merge. **Done:** the owner accepted the post-merge verification and the 30-test reconciliation. PR [#10](https://github.com/swapnilpuri/RAG-w-chunks/pull/10) was reviewed **APPROVED_FOR_MANUAL_MERGE_WITH_LIMITATIONS** at head `a1e2876ca72a3e8bf20ff72a67d16f08f3de0845` (base `1d368d2`) and merged manually by the owner as `10da7e9dfb35a229c164835b7ad10b7ef6863729`. Post-merge verification: [M0_RECONCILIATION_REPORT.md §15](M0_RECONCILIATION_REPORT.md#15-documentation-merge-verification-and-conditional-closure).
5. Human records final M0 closure here. **Done:** the owner gave the final gate-5 acknowledgment after the closure record PR #11 was merged (record in §4.3). *Previously recorded state: "Open. Gates 1–4 are complete, and M0/M0.1 are conditionally closed (§4.2). Only the owner's final closure record remains."*

### 4.2 Owner decisions after the documentation review (2026-12-09)

| Decision | Recorded wording |
|---|---|
| Post-merge verification | Accepted, including the reconciliation of the 30-test Maven result (demorag 1, ingestion 29). |
| PR #10 | APPROVED_FOR_MANUAL_MERGE_WITH_LIMITATIONS at the exact reviewed head `a1e2876`. The documented independent-review and publication-scan limitations are accepted. Merged manually by the owner. |
| POI / Commons Compress | The OOXML writer incompatibility stays under **ARCH-002**. No separate finding. Remediation in M1.4 alongside SEC-004b. |
| Preservation | All 49 findings, their approved allocations and all remaining obligations. The approved architectural decisions (§4.1) and the revised roadmap. The existing PostgreSQL volume, its database contents and the 3072-dimensional embeddings. |
| Not authorised | Automatic merges, application changes, database changes, deployment, M1 implementation. |

M1.1 needs separate authorisation after these gates.

### 4.3 Final closure acknowledgment (gate 5), 2026-12-09

*Recorded in the authorised M1.1-A documentation update, as directed by the owner (no standalone M0 closure PR).*

| Item | Record |
|---|---|
| Closure record PR | [#11](https://github.com/swapnilpuri/RAG-w-chunks/pull/11), reviewed head `afe57f27da1dff6973e1779191afd16664064c5e` (base `10da7e9`) |
| Merge | `1187851884546f312e4712574e4be4e9be4c3f6f`, merged manually by the owner 2026-12-09T19:14:17Z |
| Final verified tree | `8078198588237f6910ad5474fba4dbe7b2be06f4` (equal to the reviewed head's tree; outside `docs/` identical to the accepted implementation baseline `1d368d2`) |
| Post-merge CI | [Run 48383476724](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48383476724) on `1187851` (push): SUCCESS (job "Build Demo RAG Service" only; TEST-004 limitation unchanged at that point) |
| Owner decision | Final gate-5 acknowledgment given. M0/M0.1 status: **CONDITIONALLY_CLOSED**. |
| Conditions carried forward | All 49 findings at their approved milestones; deferred HD decisions at their gates; the limitations in [M0_RECONCILIATION_REPORT.md §14.7](M0_RECONCILIATION_REPORT.md). |
| M1.1 starting baseline | `main` @ `1187851884546f312e4712574e4be4e9be4c3f6f`, tree `8078198588237f6910ad5474fba4dbe7b2be06f4`. The M1.1 detailed plan was approved by the owner on 2026-12-09; M1.1-A is the first authorised package ([docs/milestones/M1.1](../M1.1/README.md)). |

### 4.4 Batch 1 conditional closure and Batch 2 decisions, 2026-12-10

*Recorded in the authorised Batch 2A (SEC-004a) documentation, as directed by the owner. Earlier rows of this record are unchanged; where a decision below supersedes an earlier recommendation, it says so.*

| Item | Record |
|---|---|
| Batch 1 (M1.1-B, M1.1-C, synthetic M1.1-D) | PR [#13](https://github.com/swapnilpuri/RAG-w-chunks/pull/13), accepted head `16cbc8a9507fa472eab0fa58d186c52f84241b55`, merged manually by the owner as `e7a1e086f5fbddacde60468ca743dee62499618a` (parents `394e8cf`, `16cbc8a`; tree `4bdfdb97a89f9b6a7fe7290f8a4c8dce869f2271`; signature verified). Post-merge run [48479644539](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48479644539): the three mandatory jobs, the hermetic lane, the database lane, the evidence checks and the compose smoke test passed; `mainprotect` active without bypass actors; 49 findings preserved. The optional dependency-graph job failed (diagnosed in Batch 2A). **Owner decision: Batch 1 CONDITIONALLY_CLOSED.** Full M1.1 acceptance and AC-M1.1-07 remain outstanding. |
| Batch 2 planning | Consolidated planning of M1.2 and M1.3 approved, with the revised sequencing: **Batch 2A** = SEC-004a only (authorised), then **Batch 2B** = the rest of M1.2 and M1.3 (not authorised). |
| Bounded M1.1 dependency exception | Batch 2 engineering may proceed on fresh, disposable and synthetic databases although AC-M1.1-07 is outstanding. No real legacy access; AC-M1.1-07 is not removed and M1.1 is not represented as accepted. |
| HD-05 (duplicates) | **Approved** for Batch 2B: skip identical content hashes (different filenames do not make identical content distinct); changed content is a separate document record; existing records and chunks are preserved; no automatic legacy hashing or backfill; no full document versioning before M6.1. |
| HD-06 (errors and API) | **Approved** for Batch 2B: classified pipeline errors; deterministic no-evidence abstention; no unnecessary model calls; additive v1 contracts that keep existing request and response fields; sanitised errors. |
| HD-08a (framework upgrade), revised | **Approved** as architecture exception **EXC-SEC-004a-01**: Spring Boot 4.1.3, Spring AI 2.0.3, Apache Camel 4.22.3 LTS on Java 21, with only the necessary compatibility changes; Flyway retained unless a compatibility need is justified; PostgreSQL, pgvector and Angular unchanged. **Supersedes** the HD-08 recommendation in §2 ("within Spring Boot 3.5.x, Spring AI to GA") and the later Spring Boot 3.5.16 / Spring AI 1.1.10 proposal, which depended on Spring Enterprise access the owner does not have. Exact versions only; any other version needs a new owner decision. |
| HD-16 (provider verification) | **Approved**: synthetic and mocked verification only; no paid provider calls. Real embedding norms, real-corpus ANN recall and live end-to-end behaviour remain outstanding and are not replaced by mocked evidence. |
| Not authorised | Batch 2B, M1.4, legacy database access, paid provider calls, enterprise dependencies, automatic merges, ruleset or branch-protection changes. |
