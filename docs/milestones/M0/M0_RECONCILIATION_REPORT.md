# M0.1 — Focused Assessment Reconciliation and Baseline Readiness

> **Status update (M0 baseline step 1, 2026-12-09):** M0/M0.1 **conditionally accepted** ([M0_HUMAN_REVIEW.md §4](M0_HUMAN_REVIEW.md#4-review-record)). The approved decisions are applied to the registers, roadmap and M1 plan; see **[§13](#13-post-acceptance-reconciliation-baseline-step-1)**, which supersedes the "proposed" wording in §3, §5.3, §5.6, §6 and §8 where they differ. M0 is not finally closed.
>
> **Original M0.1 status:** READY_FOR_M0_ACCEPTANCE_WITH_LIMITATIONS (2026-12-09). M0 is **not** accepted until a human records the decision in [M0_HUMAN_REVIEW.md §4](M0_HUMAN_REVIEW.md#4-review-record).
> **Scope:** focused reconciliation of the M0 package. No production code, schema, CI, dependency or Git-state changes. No commits, pushes, merges or PRs. M1 not started.
> **Directions HD-01, HD-02, HD-04 and HD-07** from the external review are treated as *proposals*, not approvals.

---

## 1. Executive summary

1. **The baseline has moved since M0.** On GitHub, PR #8 (`cleanup/blog-prep` → `main`) was merged on 2026-12-09 at 05:08 UTC. That was about two hours before the M0 documents were finalised, but M0 read a stale local `origin/main`. Remote `main` is now `e13f165`, a merge commit whose **tree is byte-identical to `cc3a174`** (tree `bae589f`). Everything M0 assessed as "committed baseline" is therefore already on `main`. Only the **uncommitted working-tree changes** remain to be reconciled.
2. **JDK 21 limitation resolved.** The locally cached `maven:3.9.12-eclipse-temurin-21` image (Temurin 21.0.10) gave an isolated JDK 21 build without installing anything. `cc3a174`/`main` pass. The working tree fails only on the two known BOMs. The BOM-stripped working tree passes (19 ingestion + 1 demorag tests).
3. **PlantUML limitation resolved.** The PlantUML jar from the installed VS Code extension rendered the diagrams. Two had syntax errors (01, 04); both are fixed and 10/10 now render.
4. **Extraction success paths verified offline:** DOCX, PDF, XLSX and MD project samples extract correctly (no DB, no model).
5. **New data-preservation risk.** A local DB volume exists (`document-streaming-ingestion-service_postgres_data`, created 2026-02-19). It predates the switch from `vector(768)`/IVFFlat to `vector(3072)`, and it runs PostgreSQL 15 / pgvector 0.5.1. M0's claim that existing databases "migrate cleanly via baseline-on-migrate, no re-embedding" does **not** hold for it. This needs a new human decision (ND-3) before M1.1 touches any existing database.
6. **Publication risk.** All 15 `docs/milestones/M0/evidence/logs/*.log` files are git-ignored by the root `*.log` rule. A plain `git add docs/` would silently drop the evidence.
7. **Findings register is sound.** Counts, allocation (40 in M1, 9 later) and evidence references check out. Proposed refinements: one severity change, a few re-allocations *within* M1 for safety and dependency reasons, and corrected npm statistics (57 vulnerable packages, 157 unique advisories).
8. **17 decisions consolidated** (§3). **Five** must be decided now: HD-15 for M0 acceptance, HD-07 for the baseline, and HD-01, HD-02, HD-04 for M1.1. Plus three small new ones (ND-1..ND-3). Everything else can wait for its milestone.

---

## 2. Git baseline reconciliation (HD-07)

Method: `git rev-parse`, `git ls-remote origin` and `gh` read-only API calls. No fetch, checkout, stash or other ref change.

### 2.1 Committed baselines (item 1–2)

| Ref | Full SHA | Notes |
|---|---|---|
| Local `main` and local `origin/main` (stale tracking ref) | `252264cbc16e3af297997e5f3616360742eb2114` | Last fetched before PR #8 merge |
| **Remote `main` (GitHub, authoritative)** | **`e13f1653365f9903e0e47b84ea81586a8ddd754e`** | Merge of PR #8; parents `252264c` + `cc3a174`; tree `bae589f59394dca3d14f964b1628f09c70d98b4c` = tree of `cc3a174`. Object not present locally. |
| `cleanup/blog-prep` local = remote | `cc3a174f3a60c73f576ee4db0b4aeb3a8ce08be5` | Up to date with `origin/cleanup/blog-prep` |
| Merge base (`main`, `cleanup/blog-prep`) | `252264cbc16e3af297997e5f3616360742eb2114` | Branch was 0 behind / 11 ahead |

**Local vs remote:** local `main` is 1 commit (the merge) behind remote `main`. `cleanup/blog-prep` is identical locally and remotely. PR #8 was merged with **0 reviews**. Its only CI check was "Build Demo RAG Service" (SUCCESS), which builds only `demorag` (TEST-004). `main` has **no branch protection**. The repository is **public** (answers M0 review question 3).

**Consequence:** the M0 assessment of `cc3a174` applies exactly to current `main`, so the review of those 11 commits *is* the M0 assessment. Recommend recording, in the M0 acceptance, that `e13f165` was retroactively reviewed via M0.

### 2.2 The 11 commits now on `main` (items 3–5)

| # | SHA | Subject | Purpose (from content) | Unrelated / notable content |
|---|---|---|---|---|
| 1 | `6549ce9` | Remove hardcoded API keys and key logging | Removes **API-key logging** statements; moves model/dimension config to `gemini-embedding-001`/3072. No key-shaped strings exist anywhere in history (`git log --all -G 'AIza…'` → none). | — |
| 2 | `174fb26` | Stop tracking runtime folders, trim knowledgebase | Adds ingestion `.gitignore`/`.gitattributes`; untracks `archive/`, `input/inprogress/.camel/` and most knowledge-base files | Explains the 12 untracked knowledge-base files now in the working tree |
| 3 | `2fe0ec1` | Align curated knowledgebase set | Re-adds `ApacheSparkCheatSheet.pdf`, `KafkaCheatSheet.pdf` (third-party, SEC-007/HD-03); renames a DOCX | Third-party content on public `main` |
| 4 | `5995055` | Fix README accuracy | README repo URL, module layout | — |
| 5 | `a595d90` | Add MIT LICENSE | Licence | Licence does not cover third-party PDFs (HD-03) |
| 6 | `d6072b9` | Code cleanup, dedupe chunk retrieval | Extracts `ChunkRetrievalService`/`ChunkResult` | — |
| 7 | `44309a5` | Unit tests for chunking; infinite-loop fix | Tests + `ChunkingService` fix | Includes the tautological overlap test (TEST-002) |
| 8 | `0d9d179` | Type chat API response | Angular service typing / error handling | — |
| 9 | `43d1e36` | Scaffold RAG services … | `init.sql` 768→3072 + HNSW (DEF-002 origin), POM/config changes | **Adds `.claude/settings.json`** (agent permission allow-list: `git add/commit/rm`). Tooling, not application. |
| 10 | `c159dd7` | "implement streaming document ingestion service…" | **Actually:** README/MAVEN_STRUCTURE rewrites + `synthetic-data/` corpus and evaluation set | Commit message does not match content |
| 11 | `cc3a174` | "initialize document ingestion service…" | **Actually:** root diagram images (`*.png`) + a 10,326-line `Overall_RAG_Sequence.eps` | Generated artifacts at repo root; message does not match content |

**Assessment:** no application-unrelated *code*. Unrelated or notable items are `.claude/settings.json`, generated images/EPS at root, the third-party PDFs, and two misleading commit messages. None of these blocks the baseline. They are already on `main` and are covered by HD-03 (third-party), DOC-003/M2 (generated diagrams) and SEC-006 (agent allow-list). No history rewrite is recommended.

### 2.3 Pre-existing uncommitted changes (items 6, 7, 8, 10)

Excludes the M0/M0.1 `docs/` package. 6 modified + 15 untracked = 21 files.

| File | State | Purpose | Risk |
|---|---|---|---|
| `…/config/EmbeddingConfig.java` | M | Javadoc example URL → `gemini-embedding-001`; final newline | **UTF-8 BOM (EF BB BF) — build breaker (DEF-001)** |
| `…/route/DocumentIngestionRoute.java` | M | File poller `include` adds `txt/md/markdown` | **UTF-8 BOM — build breaker (DEF-001)**; widens ingestion to text files (intended) |
| `…/entity/DocumentChunk.java` | M | `columnDefinition` `vector(768)` → `vector(3072)` | Low at runtime (`ddl-auto=none`); aligns entity with `init.sql`; partial DEF-004 |
| `…/processor/DocumentProcessor.java` | M | TXT/MD/markdown support (UTF-8); explicit imports | Low; unused non-streaming path (ARCH-002) |
| `…/processor/StreamingDocumentProcessor.java` | M | TXT/MD support; switch expression; DOCX reader no longer closes the document inside try-with-resources; comments clarify that PDF/DOCX/XLSX are not truly streamed | Low. M0.1 probe: HEAD and working tree extract DOCX identically, so the DOCX change is resource handling (no double close), not a functional fix. **New minor risk:** if `new XWPFDocument(fis)` throws (corrupt DOCX), `fis` is not closed. On Windows the open handle can stop Camel moving the file to `failure/` (same pre-existing pattern in `getXlsxReader`). Address in M1.2 (DEF-012). |
| `puml/rag_diagram.puml` | M | Hidden layout arrows `up` → `down` | None (renders in M0.1) |
| `…/src/test/…/processor/DocumentProcessorTest.java` | ?? | 2 tests: MD extraction | None; pass on JDK 21 |
| `…/src/test/…/processor/StreamingDocumentProcessorTest.java` | ?? | 3 tests: MD/markdown/TXT readers | None; pass on JDK 21 |
| `document-streaming-ingestion-service/.env.example` | ?? | Template: `GOOGLE_API_KEY` placeholder, `DB_USERNAME=rag_user`, `DB_PASSWORD=rag_password` | No secret (values equal the public compose defaults). Under SEC-006 the default password should become a placeholder in M1.1; do not edit the user's file now. |
| `BLOG.md` | ?? | 364-line personal blog draft about the project | Not application code. Publishing it is an editorial decision (ND-2). |
| `knowledgebase/AppA–AppD *.docx`, `AppE *.pdf`, `AppF *.md`, `AppG *.xlsx` (7) | ?? | Project-style sample documents (previously tracked, untracked in `174fb26`) | Likely project-owned. Licence/provenance not recorded (HD-03). |
| `knowledgebase/CoreJavaCheatSheet.pdf`, `HTML5CheatSheet.pdf`, `JavaConcurrencyEssentials.pdf`, `PythonCheatSheet.pdf`, `ReactjsCheatSheet.pdf` (5) | ?? | Third-party publications | **Must not be committed** to a public repo without a licence (SEC-007, HD-03) |

- **BOM files (item 8):** `document-streaming-ingestion-service/src/main/java/com/learning/rag/config/EmbeddingConfig.java` and `document-streaming-ingestion-service/src/main/java/com/learning/rag/route/DocumentIngestionRoute.java`. No other changed or new file has a BOM. The `LF will be replaced by CRLF` warnings on two files come from `core.autocrlf` and are harmless.
- **Local configuration, credentials, generated artifacts (item 10):** `.env` files exist locally and are correctly ignored (root `.gitignore:40`). `.claude/settings.local.json` is ignored by the user-global ignore file. Runtime folders (`input/`, `archive/`, `failure/`), `target/` and `node_modules/` are ignored. No credentials were found in any uncommitted file. The only "do not commit" items are the 5 third-party PDFs. **Inverse problem:** the M0 evidence `*.log` files are ignored and *must* be committed explicitly (§9).

### 2.4 Inclusion recommendation (items 9, 11)

| Group | Include in authoritative baseline? | Separate human decision? |
|---|---|---|
| 5 Java changes (BOMs stripped) + 2 new tests + `rag_diagram.puml` | **Yes**: they build and pass on JDK 21 and add the TXT/MD support the synthetic corpus needs | **ND-1**: authorise the 2 × 3-byte BOM removal |
| `.env.example` | **Yes** (documents required variables) | No (password placeholder change belongs to SEC-006 in M1.1) |
| `BLOG.md` | **No**, not in the baseline PR. Optional separate docs PR. | **ND-2** |
| 7 project-style knowledge-base files | **No** (pending HD-03 provenance) | HD-03 |
| 5 third-party cheat-sheet PDFs | **Never** without a licence | HD-03 |

### 2.5 Proposed reconciliation sequence (minimal, safe)

All steps are performed by the human (or by an agent only after explicit authorisation). Steps 1–2 change no files.

| Step | Action | Safety notes |
|---|---|---|
| 1 | `git fetch origin` | Updates remote-tracking refs only; working tree untouched |
| 2 | Verify `git rev-parse origin/main` = `e13f165…` and `git diff --stat cc3a174 origin/main` is empty | Confirms trees are identical |
| 3 | `git switch -c baseline/wt-text-md-support origin/main` | Uncommitted changes carry over without conflict because the trees are identical. Do **not** stash or reset. |
| 4 | **ND-1 (separately authorised):** strip the leading BOM from the 2 files (bytes only; no other edit) | Prerequisite to compile |
| 5 | Verify: `docker run --rm -v "<repo>:/src" -w /src maven:3.9.12-eclipse-temurin-21 mvn -B clean test` on a **copy** without `.env` (see Appendix A) | Expect 1 + 19 tests passing |
| 6 | Stage **only** the 5 Java files, 2 tests, `rag_diagram.puml`, `.env.example`. Suggested commits: (a) entity 3072 mapping; (b) TXT/MD ingestion support + tests; (c) diagram layout. | Never `git add -A` (would pick up `BLOG.md` and third-party PDFs) |
| 7 | PR-1 → `main`. Gates: human review; JDK 21 build log attached (CI does not build ingestion); confirm no BOM: `git diff --cached` shows no `﻿` | — |
| 8 | After merge: optionally create an annotated tag `m1-baseline` on the merge commit (publishing the tag is a push, so it needs authorisation) | Gives M1 a fixed, reproducible starting SHA |
| 9 | PR-2 (documentation, §9) from updated `main` | Records the final baseline SHA |
| 10 | M1.1 branches from the tagged baseline | — |

**Alternative if ND-1 is declined:** leave the working-tree changes out of the baseline (`main` = `e13f165` as is). M1.2 then re-implements TXT/MD support. This costs rework and loses the user's tests.

**Housekeeping (no decision needed now):** stale open PR #5 (`Q-DEV-issue-4`, "Resolve the issue in the pom file", Oct 2025) targets `main` and touches the POM. Close or rebase it before M1.1 changes the POM (enforcer).

---

## 3. Consolidated human decisions (HD-01 … HD-17)

### 3.1 Decision table

Gate categories: **A** = M0 acceptance · **B** = baseline reconciliation · **C** = M1.1 · **D** = later M1 sub-milestone · **E** = defer to M2+.

| ID | Decision | Options | Recommended | Rationale | Blocks | Approve now? | Deferrable? | Consequence of deferral | Cat. |
|---|---|---|---|---|---|---|---|---|---|
| HD-15 | Roadmap changes RC-1..RC-10 | accept / modify / reject each | **Accept, with modifications M-1..M-3 (§8)** | Sub-milestones keep review and rollback small; security and observability arrive progressively | M0 acceptance | **Yes** | No | M0 cannot be accepted; M1 has no approved structure | A |
| HD-07 | Baseline and landing of uncommitted work | (a) land working-tree changes on `main` via PR-1 (BOMs stripped); (b) discard them; (c) leave them out and redo in M1.2 | **(a)** using the §2.5 sequence | Committed part already on `main` (PR #8); the changes are small, build and are tested | Baseline, M1.1 | **Yes** | No | No reproducible starting SHA for M1 | B |
| HD-01 | Vector index for 3072-d embeddings | (a) exact only; (b) `vector(3072)` + `halfvec(3072)` expression HNSW + exact rerank; (c) reduce dims + re-embed; (d) binary quantization + rerank | **(b)**, refined per §3.3 (cosine opclass, `ef_search` ≥ candidates, exact path kept as reference); (c)/(d) as M7 experiments | Fixes DEF-002 without re-embedding conforming data; verified on pgvector 1.0.0 in M0 | M1.1 | **Yes** | No | M1.1 migration and retrieval query cannot be specified; retrieval stays a sequential scan | C |
| HD-02 | Supported JDK | 21 LTS / 25 LTS | **21** as supported build and runtime; enforcer allows `[21,26)`; CI and containers on 21 | Verified in M0.1 (isolated container); POM targets 21; JDK 27 fails (Lombok) | M1.1 | **Yes** | No | DEF-003 enforcement undefined | C |
| HD-04 | Schema ownership and migration location | Flyway in ingestion; central `database-migrations` module; `rag-core` | **Central `database-migrations` module** as sole schema owner; services run Flyway *validate* only; `rag-core` code sharing stays a separate M2 decision | Avoids competing initialisation and a demorag → ingestion dependency; no later move (§3.4) | M1.1 | **Yes** | No | M1.1 cannot place V1/V2 | C |
| HD-05 | Duplicate / re-upload policy | reject by filename / skip identical hash + version changed / replace | Skip identical hash (0 provider calls); same name + changed hash = new version, old retained until M6.1 | Removes filename-as-identity (DEF-010) without data loss | M1.2 | No | Until M1.2 starts | C1.2-d blocked | D |
| HD-06 | API behaviour changes in M1.3 | accept / modify each (503 on failure, no LLM call on no-evidence, GET without query → 400, additive fields) | Accept all; keep `POST {query}` and existing fields | Fixes DEF-013/014/019; compatible for the only client (chat-ui) | M1.3 | No | Until M1.3 | M1.3 blocked | D |
| HD-16 | Budget for paid model calls | none / bounded per milestone | Bounded: first use in M1.3 for a small live check (embedding norms, ANN recall on real vectors, one end-to-end answer); cap set by owner | Live quality and normalisation are unverifiable otherwise | M1.3 live checks | No | Until M1.3 | Live-model limitations stay open; mocks only | D |
| HD-08 | Dependency upgrades | patch only / minor within lines / Spring AI GA | **Staged:** SEC-004a = Spring Boot 3.5.x latest patch + Spring AI GA at **start of M1.3**; SEC-004b = Camel 4.x LTS, POI/commons-compress, Angular 20.3.x patch, removal of unused `google-cloud-aiplatform` in M1.4 | M1.3 rewrites code on the Spring AI API; upgrading after it means rework (§5.5) | M1.3 (part a), M1.4 | No | Until M1.3 | Rework of M1.3 code; vulnerable runtime for longer | D |
| HD-03 | Third-party PDFs / knowledge base | keep / remove from tracked tree / remove + rewrite history / replace with owned samples | Remove the 2 tracked third-party PDFs from the tree going forward (no history rewrite); never commit the 5 untracked ones; keep App* samples only with recorded provenance; tests use `synthetic-data/` | Public repo; licences unverified | M1.4 (removal); baseline PR only needs *exclusion*, which is the default | No | Until M1.4 | Continued public distribution of possibly unlicensed files | D |
| HD-11 | Identity | API key / Keycloak OIDC / other IdP | **HD-11a (before M1.4):** API key + rate limit + daily call budget. **HD-11b (before M3.2):** IdP choice (Keycloak recommended) | Minimal boundary early; full identity with KB model | M1.4 / M3.2 | No | 11a until M1.4; 11b until M3.2 | SEC-001 unresolved | D/E |
| HD-14 | Tracing backend | Langfuse / Jaeger-Tempo / none | OTEL instrumentation from M3.1; backend chosen at M3.1 | Instrumentation is backend-agnostic | M3.1 | No | Yes | None before M3.1 | E |
| HD-09 | Evaluation runtime | Java only / Java + Python worker | Java for deterministic metrics (M4.1); decide Python at M4.2 | No need before judged metrics | M4.1 | No | Yes | None | E |
| HD-12 | Object storage | local FS / MinIO-S3 | Local FS until upload exists | YAGNI | M6.1 | No | Yes | None | E |
| HD-10 | Sparse search | PostgreSQL FTS / BM25 extension / OpenSearch | PostgreSQL FTS first, measured | No new infrastructure until justified | M8 | No | Yes | None | E |
| HD-17 | Graph store | Apache AGE / Neo4j | **Architecture decision record (ADR) based on a comparative spike, approved before any M10.1 implementation.** The spike runs as M10.1 step 0 (or at the end of M9). | Meets the "graph DB selected before M10 implementation" requirement | M10.1 | No | Yes | None before M10 | E |
| HD-13 | Fine-tuning in scope | yes / conditional / no | Conditional on M7/M9 evidence. The *principle* is approved with RC-8; the go/no-go is decided before M15. | Avoids training infrastructure without evidence | M15 | Principle via HD-15 | Go/no-go yes | None | E |

### 3.2 Exact recommended approval wording

Copy into [M0_HUMAN_REVIEW.md §4](M0_HUMAN_REVIEW.md#4-review-record) (edit as needed):

```text
HD-15 APPROVED: Roadmap changes RC-1..RC-10 accepted with modifications M-1 (security and test-safety items
       moved within M1 per M0_RECONCILIATION_REPORT §6), M-2 (minimal observability slice ARCH-004a in M1.4)
       and M-3 (graph-store ADR approved before M10.1 implementation). M0-M19 otherwise unchanged.
HD-07 APPROVED: The authoritative committed baseline is origin/main e13f1653365f9903e0e47b84ea81586a8ddd754e
       (tree identical to cc3a174, assessed in M0). The pre-existing working-tree changes (5 Java files with
       BOMs removed, 2 new tests, puml/rag_diagram.puml, .env.example) are landed on main via a single
       reviewed PR per §2.5. BLOG.md and all knowledgebase/ files are excluded. M1 starts from the merge commit of that PR.
ND-1  AUTHORIZED: Remove only the leading UTF-8 BOM (3 bytes) from EmbeddingConfig.java and
       DocumentIngestionRoute.java as a prerequisite of the baseline PR. No other change to those files.
HD-01 APPROVED (direction, for implementation in M1.1): retain vector(3072) full-precision embeddings;
       add an HNSW expression index on embedding::halfvec(3072) for candidate retrieval; rerank candidates
       exactly on the original vector column; keep exact full-precision search as the ANN reference path;
       make candidate count and final top-K independently configurable (ef_search >= candidate count);
       verify index use with EXPLAIN; report recall@k of ANN vs exact; no re-embedding of schema-conforming data.
       Operator class to follow the similarity metric (cosine recommended unless unit norm is verified).
HD-02 APPROVED [Step 1: approved with range [21,22) instead of [21,26), see §13]: Java 21 LTS is the supported build and runtime baseline, enforced by maven-enforcer,
       CI (setup-java 21) and container images (temurin 21). Builds on JDK 22-25 may be tolerated by the
       enforcer range [21,26) but are unsupported. No machine-wide Java changes; use container or per-shell JDK 21.
HD-04 APPROVED (direction): Flyway is the sole schema migration mechanism, owned by a central,
       independently executable database-migrations module. Ingestion and retrieval services do not create
       or alter schema (Flyway validate only; Spring AI vector-store initialize-schema stays false).
       Existing databases are adopted only after a conformance check and backup (see ND-3).
ND-3  DECIDED [Step 1: preserve volume, all contents and embeddings, see §13]: Existing local volume document-streaming-ingestion-service_postgres_data is
       [ ] to be preserved and adopted (authorize read-only schema inspection + pg_dump backup in M1.1)
       [ ] disposable dev data (may be recreated; no adoption required).
--- later gates (record when reached) ---
HD-05 (before M1.2), HD-06 / HD-08 / HD-16 (before M1.3), HD-03 / HD-11a (before M1.4),
HD-14 (M3.1), HD-11b (M3.2), HD-09 (M4.1), HD-12 (M6.1), HD-10 (M8), HD-17 (before M10.1 implementation), HD-13 (before M15).
```

### 3.3 HD-01 technical assessment (vector indexing)

The proposed direction is sound and matches M0 option B+C. Refinements and safety conditions:

| Topic | Assessment |
|---|---|
| **pgvector version** | `halfvec` needs pgvector ≥ 0.7.0. HNSW on `halfvec` supports up to 4,000 dims. Iterative index scans (needed when a `WHERE` filter is combined with ANN) need ≥ 0.8.0. M0 verified 1.0.0. **Minimum: 0.8.0, pinned by tag and digest.** The current image (`ankane/pgvector:latest`, 0.5.1) cannot do any of this. |
| **Operator class** | M0 proposed `halfvec_ip_ops` with `<#>`. That is correct only for unit-norm vectors, and unit norm is **unverified** (DEF-017; live check needs HD-16). **Recommend `halfvec_cosine_ops` with `<=>`**: identical ranking for unit vectors, still correct otherwise, and no need to rewrite stored embeddings to normalise them. |
| **Query form** | Stage 1: `ORDER BY embedding::halfvec(3072) <=> CAST(:q AS halfvec(3072)) LIMIT :candidates` (the expression must match the index exactly). Stage 2: rerank those ids with `embedding <=> CAST(:q AS vector(3072))`, take top-K, then apply the similarity threshold *after* the rerank. Thresholds inside stage 1 stop index use or shrink results. |
| **Candidate pool** | HNSW returns at most `hnsw.ef_search` rows (default 40). **Set `SET LOCAL hnsw.ef_search` ≥ candidate count** per query (or per transaction), or a candidate pool > 40 silently returns 40. `candidates` and `topK` are independent properties. |
| **Exact reference** | Ordering by the un-cast `vector` column has no usable index, so it is a sequential scan: the exact path is free and must stay available (property flag) for recall benchmarks and as the fallback. |
| **Index-use verification** | `EXPLAIN (ANALYZE, BUFFERS)` must show `Index Scan using … hnsw`. Test fails if the plan regresses to a sequential scan. |
| **Recall benchmark** | M1.1: generated unit and non-unit vectors (as in M0 C1) at several `ef_search`/candidate settings. M1.3 (HD-16): real embeddings of the synthetic corpus. AC-M1.1-04 currently says "synthetic corpus", which needs paid embedding calls before HD-16 is approved; reword it to "generated vectors". |
| **Migration safety** | Build with `CREATE INDEX CONCURRENTLY`. That cannot run inside a transaction, so the Flyway script needs `executeInTransaction=false` (script config). Set `maintenance_work_mem` high enough for 3072-d HNSW. The index is additive: no column change, no table rewrite. |
| **Fallback** | If extension < 0.8, the index is missing or invalid, or ANN is disabled, use the exact query. Log the active mode at startup and expose it in the response `strategy` field (DEF-019). |
| **Rollback** | `DROP INDEX CONCURRENTLY …` restores the previous behaviour; data unchanged. **Flyway Community does not execute undo (`U__`) scripts**, so provide a manual rollback SQL and a `flyway repair` procedure. (Correction to the M1 plan's "undo script".) |
| **Re-embedding** | Not required for schema-conforming 3072-d data. **May be required** for the existing local volume if it holds 768-d `text-embedding-004` vectors (ND-3). |

### 3.4 HD-04 technical assessment (database migrations)

The central `database-migrations` module is the better choice over "Flyway in ingestion". Architectural concerns and their mitigations:

| Concern | Recommendation |
|---|---|
| Who executes migrations at run time | The module produces (1) a JAR with `db/migration` resources and (2) an executable entry point: Flyway Maven plugin, or a one-shot `flyway/flyway` container in the root compose with `depends_on: service_completed_successfully`. Services set `spring.flyway.enabled=true` with a `FlywayMigrationStrategy` that calls **`validate()` only**, so they fail fast if the schema is behind and never migrate. |
| Competing initialisation | Remove `init.sql` from `docker-entrypoint-initdb.d`. Keep `spring.ai.vectorstore.pgvector.initialize-schema=false` and `ddl-auto=none`, with a test asserting both. Profile-gate the debug write path (`/api/debug/add-test-document` writes into `document_chunks`; SEC-002) as a second writer, in M1.1. |
| Tests | Both services take the migrations JAR in test scope; Testcontainers applies them. This removes the need for demorag to depend on ingestion. |
| `CREATE EXTENSION vector` | Needs superuser. Fine for compose (POSTGRES_USER), but a managed DB may need DBA pre-provisioning. Keep it in V1 with `IF NOT EXISTS` and document the prerequisite. |
| **Existing-database adoption** | Do **not** set `baselineOnMigrate=true` permanently: it would baseline *any* non-empty schema. Use an explicit, one-time `flyway baseline -baselineVersion=1` after a **conformance check** script that verifies tables, column types (`vector(3072)`), constraints and indexes. Known legacy variants: **V0a** (`7bba3a1`: `vector(768)` + IVFFlat cosine) and **V0b** (`43d1e36`: `vector(3072)`, init aborted at HNSW, so the secondary indexes `chunks_document_id_idx` and `document_master_filename_idx` are also missing). V0b needs a V1.1 that creates the missing secondary indexes with `IF NOT EXISTS`. V0a needs an owner decision (re-embed or recreate; ND-3). |
| PostgreSQL major version | `pgvector/pgvector:pg17` cannot open a PG15 data directory. Adoption path: a **same-major (pg15) pgvector ≥ 0.8 image** + `ALTER EXTENSION vector UPDATE`, or `pg_dump`/`pg_restore` into pg17. A PG major upgrade is a separate, backup-protected step. |
| Backup and recovery | Mandatory `pg_dump -Fc` before adoption. Restore-test the dump in a disposable container. Record row counts and content checksums before and after (AC-M1.1-03). |
| Module scope creep | The module holds only SQL, Flyway config and the conformance check. Shared Java code (`rag-core`) stays a separate M2 decision. |

---

## 4. HD-02 Java baseline (verification)

| Item | Result |
|---|---|
| JDK 21 on host? | No JDK 21 installation. Found JDK 24 (Corretto), 25 (×4, incl. IDE runtimes), 27 (on PATH, `JAVA_HOME`). Machine-wide settings untouched. |
| Isolated JDK 21 | Locally cached image `maven:3.9.12-eclipse-temurin-21` (Temurin 21.0.10 LTS). Builds ran on scratch copies containing no `.env` and no runtime folders, with the host Maven cache mounted **read-only** (`maven.repo.local.tail`), in a disposable container (`--rm`) with no DB. |
| `cc3a174` (= `main` tree) | **PASS**: demorag 1, ingestion 14 tests |
| `252264c` (old `main`) | **PASS**: 1 / 1 |
| Working tree as is | **FAIL**: `illegal character: '﻿'` in the two BOM files (DEF-001 reproduced on 21) |
| Working tree, BOMs stripped (scratch only) | **PASS**: 1 / 19 |
| Recommendation | Supported = 21 (HD-02). Enforcer `requireJavaVersion [21,26)` + `maven.compiler.release=21`. CI `setup-java 21` is authoritative. Local developers use the container command (Appendix A) or a per-shell `JAVA_HOME`. Maven toolchains are optional. |

---

## 5. Findings register reconciliation

### 5.1 Counts and structure (verified)

49 findings: 2 Critical / 16 High / 23 Medium / 8 Low. 28 `VERIFIED_RUNTIME` / 21 `VERIFIED_STATIC`. Allocation: M1.1 5, M1.2 10, M1.3 11, M1.4 14 (= 40); M2 3, M3 3, M3.2 1, M6.3 1, M7 1 (= 9). All match the M1 plan. Every finding has evidence, remediation, milestone and acceptance criteria.

### 5.2 Evidence references

- All source-file references in `findings.json` resolve to files in the tree.
- All cited evidence logs exist, **but all 15 `.log` files are git-ignored** (root `.gitignore:37 *.log`). They must be force-added on publication (§9).
- Four runtime findings cite runtime observations without naming an evidence file. Pointers to add when the register is next regenerated: ARCH-001 → `ankane-init.log`; TEST-003 → `mvn-*-jdk25.log` (`Started document-file-polling`); ARCH-002 → `deps-ingestion.txt`; DOC-001 → `mvn-head-jdk27.log`, `ankane-init.log`.
- Redaction gaps fixed in M0.1 (one URL-encoded path, OS user name in 6 logs).

### 5.3 Severity and classification review (proposed in M0.1; **applied in step 1**, §13.4)

| Finding | Current | Proposal | Reason |
|---|---|---|---|
| DEF-001 | Critical, M1.1 | Keep Critical; **re-scope** as a baseline-PR prerequisite (ND-1). The preventive part (`.editorconfig`, CI BOM check) stays in M1.1. | Exists only in uncommitted changes; `main` is unaffected |
| TEST-001 | High | **Medium** | Two test-setup failures (missing `HttpClient` provider, stale title assertion); no product defect |
| DEF-004 | High, static | Keep High; add environmental evidence | The existing local volume likely has `vector(768)` while code writes 3072: a real runtime mismatch (§3.4) |
| DEF-008 | Static | Runtime-consistent (harness `after-mid-failure`) | Evidence already shows the runtime behaviour |
| SEC-007 | Medium | Keep; note repository confirmed **public** | Answers review question 3 |
| SEC-004 | High | Keep High until triage (§5.5) | Angular runtime XSS advisories and network-reachable Tomcat/Spring MVC |

### 5.4 Overlaps and dependencies (no merges recommended; cross-link instead)

| Cluster | Findings | Single owner / note |
|---|---|---|
| Schema and migrations | DEF-002, ARCH-001, DEF-004 | One M1.1 work package (HD-01/HD-04) |
| Error taxonomy | DEF-013, DEF-014, SEC-009, PERF-004 | C1.3-a owns the taxonomy; PERF-004 adds TIMEOUT |
| Context builder | DEF-015, DEF-016, PERF-002 | C1.3-b/c |
| Chunker | DEF-005, DEF-006, DEF-007, TEST-002 | C1.2-a; TEST-002 supplies the failing-before tests |
| Hermetic tests | TEST-003 and the ".env loaded by tests" part of SEC-006 | **Overlap:** TEST-003 should own test isolation; SEC-006 keeps compose, header and default credentials |
| Dependencies | SEC-004 and ARCH-002 | Removing unused `google-cloud-aiplatform` (ARCH-002) likely removes the `grpc-netty-shaded` and `guava 32.1.3` advisories (confirm with `dependency:tree`) |
| Untrusted files | SEC-005, PERF-003 | Size limits (M1.4) mitigate PERF-003 (M6.3) |
| BOM | DEF-001, DEF-020 | One CI check covers both |
| Citations | DEF-019 → DEF-022 | UI sources need API citations first |
| Cost abuse | SEC-001, SEC-002, DEF-014 | All feed the paid-call exposure |
| Similarity / index | DEF-017 ↔ DEF-002 | The operator class chosen in M1.1 must match the similarity semantics fixed in M1.3 (cosine recommended, §3.3) |

### 5.5 Dependency vulnerability triage (from M0 evidence; no upgrades performed)

**Java (OSV, 269 artifacts):** 26 artifacts with advisories, 86 artifact–advisory matches. Two advisory IDs are duplicate matches: `GHSA-xxph-c9ww-hj94` (guava 32.1.3-jre and 33.4.0-android) and `GHSA-q62f-h9x2-gcqc` (spring-ai-client-chat and spring-ai-model). The evidence file truncates the ID lists of three artifacts (jackson-databind 12→8, tomcat-embed-core 20→8, spring-webmvc 13→8), so the exact unique count cannot be derived. It is ≥ 63 and ≤ 84. Fix versions were not recorded in the evidence.

| Group | Artifacts (version) | Direct / transitive | Exploitability in this system | Remediation path | Upgrade risk |
|---|---|---|---|---|---|
| Spring Boot-managed | tomcat-embed-core 10.1.46 (20), spring-web/webmvc/core/expression 6.2.11, spring-boot(+autoconfigure) 3.5.6, jackson-core/databind 2.19.2, logback-core 1.5.18, log4j-api 2.24.3, micrometer-core 1.15.4, postgresql 42.7.7, spring-data-commons 3.5.4, spring-retry 2.0.12 | Transitive, **managed by parent 3.5.6** | Tomcat/Spring MVC are reachable over HTTP on port 8081, unauthenticated, on all interfaces (SEC-001), so they are the most relevant. Jackson matters only if polymorphic typing is used (unverified). Driver and logging: low. | Bump Spring Boot within 3.5.x | Low |
| Spring AI 1.1.0-M3 | spring-ai-client-chat, -model, -vector-store | Direct (BOM property) | Milestone build in the request path | Spring AI 1.1.x GA (SEC-004a, start of M1.3) | **Medium**: API changes in Google GenAI modules |
| Document parsing | commons-compress 1.24.0, poi-ooxml 5.2.5 | **Direct pins** in root `dependencyManagement` (the pin itself holds back fixes) | Reachable via ingested files (SEC-005) | Bump pins | Low–medium (POI minor) |
| Camel | camel-support 4.2.0 | Transitive of direct `camel.version` 4.2.0 | Local file polling only | Camel 4.x LTS aligned with Boot 3.5 | **Medium**: camel-spring-boot alignment |
| Google libraries | guava (2 versions), protobuf-java 3.25.1, grpc-netty-shaded 1.60.0 | Transitive (google-genai, **unused** google-cloud-aiplatform) | Low | Remove aiplatform (ARCH-002) and re-check | Low |
| Dev-only | spring-boot-devtools 3.5.6 | Direct, optional runtime | Dev only; not in production artifact if packaged correctly | Boot bump | Low |

**npm (chat-ui `npm audit`):** **57 vulnerable packages** (by highest severity: 4 critical, 36 high, 16 moderate, 1 low) and **157 unique advisories**. M0 described this as "57 advisories", which is corrected in M0.1. 12 are direct dependencies:

| Group | Packages | Shipped to browser? | Exploitability | Fix |
|---|---|---|---|---|
| Angular runtime | `@angular/core`, `common`, `compiler`, `forms`, `platform-browser`, `router` (high) | **Yes** | XSS advisories concern i18n, SVG/MathML and sanitisation bypasses. The app has **no** `@angular/localize`, `@angular/ssr` or `platform-server`, so the i18n, SSR, hydration and `HttpTransferCache` advisories do not apply. Sanitisation-bypass items depend on template patterns (unverified). | Non-breaking within 20.3.x (npm `fixAvailable: true`, not semver-major) |
| Angular tooling | `@angular/build`, `cli`, `compiler-cli` (high) | No (build time) | Developer machine / CI only | Same 20.3.x patch |
| Critical transitive | `cross-spawn`, `piscina`, `proxy-addr`, `tar` | No (build/dev server) | Dev tooling only | Fix available |
| Test tooling | `karma`, `karma-jasmine` (moderate; fix is semver-major), `karma-jasmine-html-reporter` (**no fix**), `glob`/`rimraf` (major) | No | Test runner only | Major bumps or replace Karma (Angular 20 supports alternatives); decide in M1.4 |

### 5.6 Milestone allocation and acceptance-criteria issues

1. AC for DEF-001 ("CI rejects BOM") and DEF-003 ("passes in CI") depend on CI that is only built in M1.4. **Move a minimal CI slice (TEST-004a) into M1.1.**
2. AC-M1.1-04 "recall on the synthetic corpus" needs real embeddings (paid, HD-16 not until M1.3). **Use generated vectors in M1.1;** real-corpus recall goes to M1.3.
3. ARCH-004, SEC-008 and TEST-005 are allocated to umbrella "M3", but M3 is split. **Allocate them to M3.1.**
4. The roadmap overview and M1 plan §2 list M1.1 dependencies as HD-01/HD-02/HD-07 and omit **HD-04**, while M0_HUMAN_REVIEW lists HD-04 as needed before M1.1. The roadmap umbrella row says "HD-01..HD-06". **Correct gate: HD-01, HD-02, HD-04, HD-07 (+ ND-1, ND-3).**

Items 1–4 are plan changes that need HD-15 approval, so they are recorded here rather than edited into the plan. *Step 1: HD-15 approved; items 1–4 applied (§13.4).*

---

## 6. M1 corrective scope validation (M1.1–M1.4 retained)

Proposed moves stay **within M1**, so the total remains 40 findings. Suffix `a`/`b` marks a finding split across sub-milestones.

| Move | From → To | Reason |
|---|---|---|
| TEST-003 (hermetic tests) + SEC-006a (tests never load `.env`; compose binds 127.0.0.1; no default DB password) | M1.4 → **M1.1** | **Safety:** today `mvn test` in the real working tree loads the real `.env` key and starts the Camel poller on the real `input/` folder. Every M1 test change risks paid calls or ingesting local files. M1.1 rewrites compose anyway. |
| SEC-002 (debug endpoints) | M1.4 → **M1.1** | **Security + data integrity:** an unauthenticated write path into `document_chunks` bypasses schema ownership (HD-04). The fix is trivial (`@Profile("dev")`). |
| TEST-004a (root reactor `verify` on JDK 21 for every PR and branch + BOM check) | M1.4 → **M1.1** | **Dependency:** M1.1–M1.3 acceptance needs CI; today CI builds only demorag on `main` |
| SEC-004a (Spring Boot 3.5.x patch + Spring AI GA) | M1.4 → **start of M1.3** | **Dependency:** avoids rewriting M1.3 code after the API upgrade |
| DEF-001 corrective part | M1.1 → **baseline PR** (ND-1) | Only exists in uncommitted changes |
| ARCH-004a (actuator health with DB check, readiness, basic request metrics; correlation id already in C1.3-a) | M3 → **M1.4** (optional, M-2) | "Observability starts with the baseline"; also needed for compose health checks and CI smoke |

### M1.1 — Build, database and environment

| Aspect | Content |
|---|---|
| Findings | DEF-002, DEF-003, DEF-004, ARCH-001, DEF-001 (preventive), TEST-003, SEC-002, SEC-006a, TEST-004a |
| Dependencies | M0 accepted; baseline PR merged (HD-07, ND-1); HD-01, HD-02, HD-04; ND-3 before any action on an existing DB |
| Bounded scope | `database-migrations` module (V1 baseline, V1.1 missing secondary indexes, V2 halfvec HNSW `CONCURRENTLY`, conformance check, manual rollback SQL); pinned pgvector ≥ 0.8 image (digest); single root compose (127.0.0.1, no default password); enforcer + `release=21` + Maven wrapper; single dimension property + startup check against `pg_attribute`; ANN-candidate + exact-rerank query behind config, with exact path retained; `test` profile (no `.env`, no Camel polling); debug controller `@Profile("dev")`; minimal CI; `.editorconfig` + BOM check |
| Explicit exclusions | Similarity-semantics change (M1.3), chunking, error taxonomy, auth, dependency upgrades, KB/version tables, re-embedding, PG major upgrade of existing volumes |
| Verification | JDK 21 CI build; fail-fast on JDK 27; Testcontainers fresh-schema test; adoption tests on fixtures built from legacy `init.sql` V0a and V0b; EXPLAIN shows HNSW; recall@k vs exact on generated vectors at several `ef_search`/candidate settings; `ef_search` ≥ candidates test; tests pass with no `.env` and blocked egress |
| Data preservation | No table rewrite; row counts + content checksums equal before/after (AC-M1.1-03); `pg_dump` + restore test before adopting any real DB; no operation against the existing volume without ND-3 |
| Regression risks | Planner skipping the index (cast mismatch); silent truncation to `ef_search`; HNSW build memory; test profile hiding real wiring (keep one Testcontainers context test); enforcer blocking JDK 27 users (intended) |
| Acceptance | AC-M1.1-01..05 (AC-04 reworded to generated vectors), plus AC-M1.4-01 and AC-M1.4-04 moved here, plus new: "CI runs the root reactor on JDK 21 for every PR" |
| Human gates | HD-01/02/04/07 + ND-1/ND-3 before start; migration scripts reviewed before merge; M1.1 acceptance review |

### M1.2 — Ingestion and chunking

| Aspect | Content |
|---|---|
| Findings | DEF-005, DEF-006, DEF-007, DEF-008, DEF-009, DEF-010, DEF-011, DEF-012, DEF-020, TEST-002 |
| Dependencies | M1.1 (migrations for V3 `content_sha256`, hermetic tests, CI); HD-05 |
| Bounded scope | Overlap and boundary invariants; per-document transaction semantics with embedding outside DB transactions; EMPTY_CONTENT failure; content hash + duplicate policy; Camel `move`/`moveFailed`; failure classification and idempotent retry; BOM-free synthetic data; property-based and Testcontainers tests; **close the parser input stream on constructor failure** (DOCX/XLSX handle leak, §2.3) |
| Exclusions | Tokenizer-aware sizing and new strategies (M6.2), versioning UI/KB (M6.1), true streaming readers (PERF-003 → M6.3), batching (PERF-001 → M7) |
| Verification | Failing-before/passing-after tests; property tests (overlap, reconstruction, no subsumed chunk, no surrogate split); 50 MB heap test; N-in/N-out file lifecycle test on Windows and Linux |
| Data preservation | Existing chunks untouched; `chunker_version` recorded; V3 is an additive nullable column; hash backfill optional and idempotent; re-ingestion only by explicit action |
| Regression risks | Changed chunk boundaries change retrieval results (expected; measure in M3.1/M4.1); Camel file options and Windows file locks; transaction refactor allowing partial writes |
| Acceptance | AC-M1.2-01..07 |
| Human gates | HD-05; sub-milestone review |

### M1.3 — Retrieval and error handling (parallel with M1.2 after M1.1)

| Aspect | Content |
|---|---|
| Findings | DEF-013, DEF-014, DEF-015, DEF-016, DEF-017, DEF-018, DEF-019, DEF-021, PERF-002, PERF-004, SEC-009, SEC-004a |
| Dependencies | M1.1 (index, query form); HD-06; HD-08 (SEC-004a first); HD-16 for live checks |
| Bounded scope | Spring Boot patch + Spring AI GA first; outcome taxonomy (ANSWERED / ABSTAINED / FAILED) with no LLM call on abstain or error; shared deterministic context builder with token budget and rank-preserving admission; batched adjacency; similarity semantics (query-side normalisation; cosine); prompt template fix; typed v1 DTOs + OpenAPI; timeouts; validated config properties |
| Exclusions | SSE streaming (M3.1), rerankers (M9), hybrid (M8), prompt-injection hardening (SEC-008 → M3.1), tracing backend |
| Verification | Contract tests (recorded v1 responses); mocked chat model call counts; byte-identical prompt snapshots; statement-count spy; slow-model timeout test; **live smoke under HD-16** (norms, real-vector ANN recall, one answer) |
| Data preservation | No rewrite of stored embeddings (cosine makes normalisation of stored data unnecessary); API remains backward compatible for `POST {query}` |
| Regression risks | Spring AI API changes; threshold semantics shift if any stored vectors are non-unit; the UI depends on `response` field shape |
| Acceptance | AC-M1.3-01..07 |
| Human gates | HD-06, HD-08, HD-16; review |

**Coordination note:** M1.2 and M1.3 both touch `EmbeddingService` code paths (ingestion vs demorag copies, ARCH-003). Keep normalisation query-side in M1.3 to avoid a cross-module conflict.

### M1.4 — Security, CI and frontend

| Aspect | Content |
|---|---|
| Findings | SEC-001, SEC-003, SEC-004b, SEC-005, SEC-006b (API key in `x-goog-api-key` header), SEC-007, SEC-010, DEF-022, TEST-001, TEST-004b, ARCH-002, DOC-001 (+ ARCH-004a if M-2 approved) |
| Dependencies | M1.1–M1.3; HD-03, HD-08 (part b), HD-11a |
| Bounded scope | API key + rate limit + daily budget; content-free logging; remaining dependency upgrades + OSV/npm audit with triage file; file size/type/zip-bomb limits; relative source paths; configurable CORS (fixes the preview CORS mismatch); UI fixes without redesign; full CI matrix (frontend, Testcontainers, secret scan, dependency scan); dead code and dependency removal; README truth; optional actuator health/metrics |
| Exclusions | OIDC/roles (M3.2), admin UI/budgets UI (M18), UI redesign |
| Verification | 401/429 tests; log-capture test; triaged advisory report; crafted-file tests; CORS preflight per profile; `ng test` headless; axe-core; CI smoke runs README commands |
| Data preservation | Existing `metadata.originalPath` rows: new rows store relative paths; rewriting existing rows only via a reviewed, reversible migration with backup (human gate) |
| Regression risks | Auth breaking the chat UI (dev key wiring); dependency upgrades; Karma major bumps |
| Acceptance | AC-M1.4-02, -03, -05, -06, -07 (01 and 04 moved to M1.1) |
| Human gates | HD-03, HD-08b, HD-11a; final M1 acceptance |

---

## 7. M0 limitation disposition

| # | Limitation | M0.1 action | Disposition |
|---|---|---|---|
| 1 | No JDK 21 verification | Isolated container builds (§4) | **Resolved** |
| 2 | No live model calls | Not authorised (no paid calls made) | Carry forward → **M1.3** under HD-16. Non-blocking for M0. |
| 3 | PDF/DOCX/XLSX success paths not verified | Offline probe (scratch copy, JDK 21, no DB/model): `AppA_PaymentGateway.docx` 676 chars, `AppE_FinancialManagementSystem.pdf` 736, `AppG_CreditPortfolioManagement.xlsx` 1,039 (streaming) / 1,009 (eager extractor; formats differ, ARCH-002), `AppF_CreditRiskManagement.md` 12,706; all non-empty, readable text. HEAD extracts DOCX/PDF/XLSX identically. | **Resolved (extraction).** End-to-end ingestion with real embeddings → M1.3 (HD-16). |
| 4 | PlantUML not rendered | Rendered with the PlantUML 1.2024.3 jar from the installed VS Code extension (no install), Smetana layout (no Graphviz). **01** (inline `skinparam { }`) and **04** (message label split across lines) had syntax errors; both fixed. 10/10 render, plus `puml/rag_diagram.puml`. | **Resolved.** Graphviz-layout rendering in CI → M2 (DOC-003). |
| 5 | GitHub Actions not executed | PR #8 run shows the existing workflow ("Build Demo RAG Service") **passed** on the baseline tree | Partially resolved. Full CI → **M1.1** (minimal) and **M1.4** (complete). Non-blocking. |
| 6 | No load tests | — | Carry forward → **M3.1** (latency baseline), **M7** (throughput), **M16/M17**. Non-blocking. |
| 7 | Angular tests failing | This is finding TEST-001, not an assessment limitation | Carry forward → **M1.4**. Non-blocking. |
| 8 | UI preview CORS mismatch | Preview runs on `http://127.0.0.1:4300`; backend CORS allows only `http://localhost:4200` (SEC-010), so the preview cannot reach a backend | Non-blocking environmental limitation; fixed by SEC-010 (**M1.4**). The M0 dev server is **still running** (node, PID 20412, `127.0.0.1:4300`). The human may stop it. |
| — | Advisories not triaged (M0 §7.7) | Partial triage (§5.5) | Full triage → **M1.4** (SEC-004b). Non-blocking. |

No limitation must be resolved before M0 acceptance.

---

## 8. Roadmap reconciliation (RC-1..RC-10)

| RC | Original allocation | Proposed | Reason | Dependencies | Impact on sequence |
|---|---|---|---|---|---|
| RC-1 | M1 single corrective milestone | M1.1–M1.4 | 40 findings; independent review and rollback per area | M1.1 first; M1.2 ∥ M1.3; M1.4 last | +3 review gates; parallelism shortens elapsed time |
| RC-2 | M3 single; identity in M18 | M3.1 (instrumentation, registry, citations, baseline runner) + M3.2 (identity and access baseline) | Authorisation before new data-access features (M6.1 upload) | M3.2 after M3.1; M6.1 depends on M3.2 | Identity moves earlier; M6 waits for M3.2 |
| RC-3 | M4 single | M4.1 deterministic metrics + CI regression check; M4.2 judged metrics + calibration | **Evaluation starts early** without waiting for judge calibration | M4.1 after M3.1; M4.2 needs judge-model authorisation | First regression gate at M4.1 |
| RC-4 | M6 single | M6.1 KB and lifecycle; M6.2 chunking strategies; M6.3 extended extraction | Lifecycle is a prerequisite for graph provenance | M6.2/M6.3 after M6.1 | M6.3 can run in parallel |
| RC-5 | M10 single | M10.1 infrastructure and extraction; M10.2 ontology, resolution, versioning | Extraction quality measured before resolution | M10.2 after M10.1; **HD-17 ADR before M10.1 implementation (M-3)** | Graph store decided by ADR before any graph code |
| RC-6 | Registry/model lifecycle in M15 | Minimal model/prompt registry + versioned pipeline configs in M3.1 | **Advanced RAG strategies independently configurable and measurable** from M4 on | M3.1 | Every later strategy (M6–M14) registers as a versioned config |
| RC-7 | Security in M18 | Minimal boundary in M1.4 (extended by **M-1**: SEC-002, TEST-003, SEC-006a to M1.1) | **Security introduced progressively**; verified exposure | M1.1/M1.4; M3.2; M18 | M18 becomes comprehensive hardening |
| RC-8 | Fine-tuning in M15 (unconditional) | Conditional on M7/M9 evidence (HD-13) | **Fine-tuning only with measurable evidence** | M7, M9, M4.2 | M15 may shrink to lifecycle only |
| RC-9 | First regression gates in M16, observability in M17 | M16/M17 harden gates and observability started in M4.1/M3.1 (extended by **M-2**: ARCH-004a minimal health/metrics in M1.4) | **Observability starts with the baseline** | M1.4 → M3.1 → M17 | No new milestone; earlier signals |
| RC-10 | M11, M14 single | Optional M11.1/M11.2, M14.1/M14.2, decided at M10/M13 planning | Scope uncertainty | Measured velocity | Decision deferred; no change now |

M0–M19 are preserved. No milestone is added or removed.

---

## 9. Documentation reconciliation and publication plan

### 9.1 Review of the M0 package

| Check | Result |
|---|---|
| Completeness | 76 files present as listed in the M0 README; all 32 acceptance-checklist items addressed |
| Internal consistency | Consistent counts (49 / 40 / 9; 220 FR; 43 NFR; 58 metrics). **Inconsistencies found:** baseline SHAs stale (corrected); npm "advisories" vs packages (corrected); "undo script" wording (corrected); existing-DB migration claim (corrected); HD-04 missing from the M1.1 gate in roadmap/M1 plan, M3 findings on the umbrella, CI-dependent ACs before CI, AC-M1.1-04 wording (§5.6, pending HD-15) |
| Requirement / finding / milestone traceability | Generator check reported 0 errors (`evidence/consistency-check.txt`; generator not in repo, so not re-run). Spot checks of finding → milestone → AC agree with the M1 plan |
| Acceptance criteria | Present for every finding and M1 sub-milestone; see §5.6 for four fixes |
| Repository and baseline references | Repository URL correct everywhere; baseline references corrected via M0.1 notes |
| Sensitive information | No secrets. Default `rag_password` and throw-away `m0_disposable` appear (both already public or harmless). Personal path and user-name residues redacted in M0.1. |
| Generated / temporary artifacts in `docs/` | None (no SVG, `target/` or temp files). Rendered SVGs were kept in scratch only. |
| Ignored files | **15 evidence logs ignored by `*.log`** |

### 9.2 Proposed documentation-only publication plan (not executed)

| Item | Recommendation |
|---|---|
| Target branch | `main` |
| Documentation branch | `docs/m0-assessment`, created from `main` **after PR-1 (baseline) is merged** |
| Files to publish | All of `docs/` (76 M0 files + this report = 77). Add the 15 logs explicitly with `git add -f docs/milestones/M0/evidence/logs/*.log` (no `.gitignore` change needed). |
| Files to exclude | Everything outside `docs/`: working-tree code (goes in PR-1), `BLOG.md` (ND-2), all `knowledgebase/` files (HD-03), `.env*` |
| PR sequence | **PR-1** baseline (§2.5) → **PR-2** docs (this plan) → M1.1 PRs. PR-2 may go first if preferred; it would then need a follow-up to record the final baseline SHA. |
| Dependency on baseline | PR-2 records the post-PR-1 baseline SHA in this report (§2.1) before merge |
| CI gates | The existing workflow runs on PRs to `main` (builds demorag; a docs-only PR passes). No new CI is required for docs. |
| Review gates | Human review of PR-2; pre-merge checks: `git diff --cached --stat` shows only `docs/` (77 files, logs included); secret-pattern grep (`AIza`, `password=`, user paths) clean; diagrams render (done in M0.1) |
| Recommended repository setting | Enable branch protection on `main` (require PR + passing check) before M1 PRs (owner action) |

---

## 10. Remaining decisions required from the human

**Required now (to accept M0 and start M1.1):**

1. **M0 acceptance** (accept / accept with changes / reject), recorded in M0_HUMAN_REVIEW §4.
2. **HD-15**: roadmap changes, with modifications M-1, M-2, M-3.
3. **HD-07**: baseline per §2.5.
4. **ND-1**: authorise the 2-file BOM removal as the baseline-PR prerequisite.
5. **HD-01**, **HD-02**, **HD-04**: technical directions for M1.1.
6. **ND-3**: existing local DB volume, preserve-and-adopt vs disposable.
7. **Authorisation to commit `docs/`** (already a field in the review record), including force-adding the 15 logs.

**New, minor:** **ND-2**: whether `BLOG.md` is published (separate PR) or stays local.

**Later gates:** HD-05 (M1.2); HD-06, HD-08, HD-16 (M1.3); HD-03, HD-11a (M1.4); HD-14 (M3.1); HD-11b (M3.2); HD-09 (M4.1); HD-12 (M6.1); HD-10 (M8); HD-17 (before M10.1 implementation); HD-13 (before M15).

**Awareness only (no decision needed now):** stale open PR #5 touches the POM; tracked `.claude/settings.json` on public `main` (SEC-006 review); the M0 Angular dev server still running on 127.0.0.1:4300.

---

## 11. M0.1 changes and side effects

**Created:** `docs/milestones/M0/M0_RECONCILIATION_REPORT.md` (this file).

**Modified (factual corrections only, each marked "M0.1" with the original text preserved):**

| File | Change |
|---|---|
| `docs/architecture/diagrams/01-existing-system-context.puml` | `skinparam rectangle { BackgroundColor #EEEEEE }` → `skinparam rectangleBackgroundColor #EEEEEE` (syntax error) |
| `docs/architecture/diagrams/04-existing-query-sequence.puml` | Message label split across two lines → joined with `\n` (syntax error) |
| `docs/assessment/BUILD_AND_TEST_BASELINE.md` | Remote `main` correction row; JDK 21 addition; npm count correction |
| `docs/project/PROJECT_SCOPE.md` | Baseline correction row |
| `docs/architecture/PROPOSED_TARGET_ARCHITECTURE.md` | Corrected conclusion on existing-DB migration, PG major version and Flyway undo |
| `docs/milestones/M0/M1_CORRECTIVE_IMPLEMENTATION_PLAN.md` | Same correction at C1.1-b "Migration" |
| `docs/milestones/M0/M0_ACCEPTANCE_CHECKLIST.md` | Items 4 and 23 → PASS (M0.1); overall note |
| `docs/milestones/M0/M0_ASSESSMENT_REPORT.md` | Limitations 1, 3, 4 annotated; PR #8 note |
| `docs/milestones/M0/M0_HUMAN_REVIEW.md` | Pointer to the consolidated table; question 1 superseded |
| `docs/milestones/M0/README.md` | Link to this report |
| `docs/milestones/M0/evidence/README.md` | Redaction and `.gitignore` note; npm count correction |
| `docs/milestones/M0/evidence/logs/m0-ingestion-harness.log` | URL-encoded scratch path → `<M0_SCRATCH>`; `started by <user>` → `<USER>` |
| `docs/milestones/M0/evidence/logs/{m0-retrieval-harness, mvn-head-jdk25, mvn-main-jdk25, mvn-root-clean-test-jdk25, mvn-wt-jdk25}.log` | `started by <user>` → `<USER>` |

**Not modified:** application code, tests, schema, compose, CI, POMs, `package.json`, `.gitignore`, `findings.json`/CSV (register proposals are in §5 only), any pre-existing user change.

**Side effects:** read-only `git ls-remote` and `gh` API queries to the user's own GitHub repository; four disposable `maven:…-temurin-21` containers (`--rm`) on scratch copies (they may have fetched public artifacts from Maven Central into the container's temporary repository; host `~/.m2` was mounted read-only); PlantUML rendered to scratch. No DB connection to any existing database, no paid model calls, no installs, no Git state changes.

---

## 12. Overall status

**READY_FOR_M0_ACCEPTANCE_WITH_LIMITATIONS.** The remaining limitations (live model behaviour, load testing, full CI, dependency triage) are non-blocking and are assigned to M1.1–M1.4 and M3.1. M0 is **not** marked accepted.

---

## 13. Post-acceptance reconciliation (baseline step 1)

Date 2026-12-09. Scope: baseline reconciliation and publication preparation only. Not M1. No architectural decision implemented, apart from the ND-1 BOM removal already in PR #9.

### 13.1 Approved decisions

As recorded in [M0_HUMAN_REVIEW.md §4.1](M0_HUMAN_REVIEW.md): HD-01, HD-02 (enforcer **`[21,22)`**, replacing the `[21,26)` proposed in §3.2 and §4), HD-04, HD-07, HD-15 (with the modifications in §13.3), ND-1, ND-2 (BLOG.md stays local; replaces §2.4 "optional separate docs PR"), ND-3 (preserve the volume, all contents and embeddings; replaces the open choice in §3.2). Deferred decisions are unchanged and unresolved: HD-03, HD-05, HD-06, HD-08, HD-09, HD-10, HD-11a/b, HD-12, HD-13, HD-14, HD-16, HD-17, each at the gate listed in §10.

### 13.2 Authoritative Git baseline (re-verified)

| Check | Result |
|---|---|
| Repository | `swapnilpuri/RAG-w-chunks` (public; default branch `main`), `origin` = `https://github.com/swapnilpuri/RAG-w-chunks.git` |
| Remote `main` after `git fetch origin --prune` | `e13f1653365f9903e0e47b84ea81586a8ddd754e`: unchanged since M0.1, so no material movement |
| Tree equivalence | `e13f165^{tree}` = `cc3a174^{tree}` = `bae589f59394dca3d14f964b1628f09c70d98b4c` (holds) |
| PR #8 | MERGED 2026-12-09T05:08:20Z, merge commit `e13f165` (parents `252264c`, `cc3a174`) |
| Baseline PR | [#9](https://github.com/swapnilpuri/RAG-w-chunks/pull/9), **draft**, base `main` @ `e13f165…`, head `baseline/wt-text-md-support` @ `54813aaf15b69173b9b57b73a95dd9d5fc37b203`, 4 commits, 9 files, mergeable. It is the HD-07 baseline PR. It was opened earlier under this branch name, so no duplicate `fix/m0-baseline-reconciliation` PR was created. |
| BOM state | `origin/main` never contained the BOMs; they existed only in the uncommitted edits. All 9 PR files at `54813aa` start without `EF BB BF`. |
| Branch protection on `main` | None (API: "Branch not protected"). Viewer permission ADMIN. Not changed. |

### 13.3 Baseline PR #9 review

| File | Classification | Inclusion |
|---|---|---|
| `config/EmbeddingConfig.java` | Javadoc example URL to `gemini-embedding-001`; final newline; **BOM removed (ND-1)** | Yes |
| `route/DocumentIngestionRoute.java` | Poller `include` adds `txt/md/markdown`; final newline; **BOM removed (ND-1)** | Yes |
| `entity/DocumentChunk.java` | `vector(768)` → `vector(3072)` (aligns with `init.sql`; partial DEF-004) | Yes |
| `processor/DocumentProcessor.java` | TXT/MD/markdown (UTF-8); explicit imports; whitespace | Yes |
| `processor/StreamingDocumentProcessor.java` | TXT/MD; switch expressions; comment clarifications; DOCX resource hand-off | Yes, with the M1.2 obligation below |
| `DocumentProcessorTest.java`, `StreamingDocumentProcessorTest.java` | 2 + 3 unit tests using `@TempDir` (no real folders) | Yes |
| `puml/rag_diagram.puml` | Hidden layout arrows `up` → `down` | Yes |
| `.env.example` | Placeholder key; DB values equal the public compose defaults | Yes (placeholder password under SEC-006a, M1.1) |

**DOCX resource-cleanup review.** On `main`, `getDocxReader` used try-with-resources. It closed the stream and document right after eager text extraction, and `DocxStreamReader.close()` then closed them a second time (harmless). On PR #9, ownership passes to `DocxStreamReader.close()`, and the only caller (`StreamingIngestionService`) uses try-with-resources, so the success path is correct and the double close is gone. **Regression (minor, failure path only):** if `new XWPFDocument(fis)` or `extractor.getText()` throws (corrupt DOCX), the `FileInputStream` is no longer closed, where `main` closed it. On Windows the open handle can stop Camel moving the file to `failure/`. The same pattern already exists in `getXlsxReader`. This is not serious enough to need a human decision before publication. It stays an **M1.2 corrective obligation** under DEF-012 (register note added). PR #9's description calls it "a pattern that already existed". That is accurate for XLSX, but for DOCX it is a small regression.

**Excluded and preserved locally (unchanged):** `BLOG.md` (ND-2), all 12 `knowledgebase/` working-tree files incl. 5 third-party PDFs (HD-03), `.env` files, `docs/` (separate PR), build outputs, database volume.

**Secret inspection:** no key-shaped strings in the PR diff. The only credential-like value is `DB_PASSWORD=rag_password`, which is already public in `docker-compose.yaml` and both `application.properties` defaults.

### 13.4 Findings reconciliation (applied; all 49 preserved)

Applied to `findings.json`, then regenerated `FINDINGS_REGISTER.md` and `findings.csv` with a generator that first reproduced the M0 files byte-for-byte. Every changed finding carries a "Reconciliation (M0 baseline step 1)" line with its original value.

| Item | Before | After |
|---|---|---|
| Severity | 2 Critical / 16 High / 23 Medium / 8 Low | **2 / 15 / 24 / 8** (TEST-001 High → Medium) |
| Evidence classification | 28 runtime / 21 static | **29 / 20** (DEF-008 → VERIFIED_RUNTIME; DEF-004 stays static with environmental note) |
| M1 allocation | M1.1 5, M1.2 10, M1.3 11, M1.4 14 (= 40) | **M1.1 7, M1.2 10, M1.3 11, M1.4 12 (= 40)**: TEST-003, SEC-002 → M1.1 |
| Later allocation | M2 3, M3 3, M3.2 1, M6.3 1, M7 1 (= 9) | **M2 3, M3.1 3, M3.2 1, M6.3 1, M7 1 (= 9)**: ARCH-004, SEC-008, TEST-005 → M3.1 |
| Split findings | — | SEC-004a (start of M1.3), SEC-006a and TEST-004a (M1.1), ARCH-004a (M1.4, mandatory). Each is counted once, at its primary milestone. |
| DEF-001 | Critical, M1.1 | Critical, M1.1, history preserved. Corrective part delivered by PR #9 (baseline prerequisite); counted and closed **once**, at M1.1 acceptance with the preventive controls. Not double-counted, not closed now. |
| Acceptance criteria | — | DEF-001, DEF-002 (HD-01 wording; generated vectors), DEF-003 (`[21,22)`) updated with the original text kept. AC-M1.1-01/-03/-04 reworded. AC-M1.4-01 and -04 moved to M1.1 (IDs kept). New: AC-M1.1-06 (minimal CI), AC-M1.1-07 (read-only legacy assessment + verified backup), AC-M1.3-08 (upgrade first), AC-M1.4-08 (mandatory health/metrics), AC-M3.1-06 (reproducible retrieval + generation baseline). |

Consistency checks after regeneration: 49 findings; every finding's milestone equals the milestone that lists it in `milestones.json`; no finding is listed twice; M1 = 40. The traceability-matrix finding table, the security assessment and the technical-debt register were updated to match. Requirement (FR/NFR) allocations are unchanged; see the note in the traceability matrix.

### 13.5 Roadmap reconciliation (HD-15 modifications, applied)

Applied to `milestones.json` and `acceptance_criteria.json`, then regenerated `IMPLEMENTATION_ROADMAP.md` and `MILESTONE_ACCEPTANCE_MATRIX.md` (generator verified byte-identical first; `MILESTONE_DEPENDENCY_MATRIX.md` unaffected because no milestone dependency changed).

| Modification | Where |
|---|---|
| Security and test-isolation corrections (TEST-003, SEC-002, SEC-006a) | M1.1 |
| Minimal CI (TEST-004a) | M1.1 |
| Permanent Java 21 enforcement, Enforcer `[21,22)` | M1.1 |
| Database adoption and read-only legacy schema assessment (HD-04, ND-3) | M1.1 |
| Spring Boot and Spring AI upgrades (SEC-004a), subject to risk-based earlier vulnerability remediation | Beginning of M1.3 |
| Mandatory minimum health and operational metrics (ARCH-004a) | M1.4 |
| Reproducible retrieval and generation baseline measurements | M3 (M3.1) |
| General-purpose evaluation framework | M4 (M4.1/M4.2) |
| Graph-store architecture decision (ADR) | Before M10.1 implementation |
| Fine-tuning conditional on measurable evidence | M15 (HD-13 go/no-go) |

### 13.6 Java 21 verification of PR #9 head (isolated)

Tree exported with `git archive 54813aa` into a session scratch folder: no `.git`, no `.env`, no `input/`/`archive/`. Command:

```bash
docker run --rm --network none -v "<SCRATCH>/verify-54813aa:/work" -v "$HOME/.m2/repository:/m2ro:ro" -w /work \
  maven:3.9.12-eclipse-temurin-21 \
  bash -c 'cp -r /m2ro /tmp/m2; mvn -B -o -Dmaven.repo.local=/tmp/m2 clean test'
```

| Run | Result |
|---|---|
| 1 (harness error) | I passed `-e GOOGLE_API_KEY=` (empty). Spring AI then switched to Vertex mode and `DemoragApplicationTests.contextLoads` failed with `Google GenAI project-id must be set!`. This is not a code defect. It does show that the context test depends on how the key variable is set (TEST-003). |
| 2 (as M0.1: variable unset) | **BUILD SUCCESS**, Temurin 21.0.10, Maven 3.9.12: demorag 1 test, ingestion **19** tests (context 1, `DocumentProcessorTest` 2, `StreamingDocumentProcessorTest` 3, `ChunkingServiceTest` 8, `StreamingChunkingServiceTest` 5), 0 failures/errors/skips. Matches the M0.1 baseline (1 + 19); the 5 new tests account for 14 → 19. |

Isolation: `--network none` (no provider or registry egress, so no paid calls possible); no credentials in the container environment (0 matching variables); offline Maven with a copy of the read-only host cache; no database (the ingestion context test passes without a DB connection). The ingestion context test **created `document-streaming-ingestion-service/input/` in the scratch copy**, which confirms the Camel poller starts in tests (TEST-003) and why the real working tree must not be used. The legacy volume `document-streaming-ingestion-service_postgres_data` (created 2026-02-19) was neither mounted nor started, and no container used it. Only metadata was read (`docker volume inspect`).

**Not verified:** frontend build and tests, database migration, vulnerability remediation, full CI. GitHub CI on PR #9 ran only "Build Demo RAG Service" (SUCCESS, [run 48363769639](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48363769639)). It runs `mvn package` in `demorag/` only and does not build or test the ingestion module.

### 13.7 Stale PR #5

`Q-DEV-issue-4-1761414318`, open since 2025-10-25, mergeability UNKNOWN. Despite its title ("Resolve the issue in the pom file"), it changes only `.github/workflows/maven.yml` (+51/−3). It builds both modules separately and adds dependency-graph submission with `permissions: contents: write, security-events: write`. **Relevance:** it contains no dependency upgrade, so it does not help SEC-004a/b. It overlaps M1.1 minimal CI (TEST-004a) and the M1.4 dependency-scan gate, and its permissions are broader than needed. Recommend that the human close it, or explicitly supersede it, when M1.1 CI is authorised. Not merged, closed or rebased here.

### 13.8 Documentation publication readiness

| Check | Result |
|---|---|
| Files | 77 under `docs/`, all untracked. **15 `evidence/logs/*.log` are git-ignored** (root `.gitignore` `*.log`) and need `git add -f` individually. |
| Secrets | None. Pattern scan (API-key, token, private-key, bearer, `password=`) over all of `docs/`: only the public `rag_password` default and the throw-away `m0_disposable` / `m0-placeholder-never-used` harness values. |
| Personal information | No user names, e-mail addresses, home directories or host names. The only personal identifier is the public GitHub owner in the repository URL. |
| Local paths | Only redaction placeholders (`<REPO>`, `<M0_SCRATCH>`, `<USER>`) and container-internal paths (`/tmp/c1.sql`, `/docker-entrypoint-initdb.d/…`). |
| Document content | Harness logs contain only generated fixtures (`m0-docA.md`, `incident-reports.md` metadata, probe statistics) and the repository's own system prompt. No content from `knowledgebase/` files or third-party PDFs (name scan: 0 hits). |
| Third-party material | `npm-audit.json` holds public advisory metadata (titles, ranges, URLs) only. |
| Residual, accepted | Process IDs, timestamps with UTC−06:00 offset, localhost test ports, tool versions. Low sensitivity; left unredacted for evidential value. |
| Redactions this step | **None needed.** The original local evidence is unchanged (backup of the pre-step-1 `docs/` kept in the session scratch area). |

**Publication plan (not executed):** after PR #9 is merged and post-merge verification passes, create `docs/m0-assessment` from the updated `main`. Run `git add docs/` and then `git add -f` for each of the 15 reviewed logs by name. Check that `git diff --cached --name-only` lists only `docs/` (77 files). Open a **draft** PR. Record the post-merge baseline SHA in §13.2 before that PR is marked ready.

### 13.9 Recommended repository protections (not applied)

On `main`: require a pull request with at least 1 approving review; require status checks to pass (today "Build Demo RAG Service"; add the M1.1 reactor check when it exists); require branches up to date; block force pushes and deletions; include administrators. **Ownership limitation:** this is a personal repository with a single admin (the owner). Required reviews cannot be met by anyone else unless a collaborator is added, and the owner can bypass protection unless "include administrators" is set. Independent review is therefore a process control.

### 13.10 Status

**READY_FOR_BASELINE_PR_REVIEW.** Gates before final M0 closure: [M0_HUMAN_REVIEW.md §5](M0_HUMAN_REVIEW.md).

*Superseded by §14: PR #9 was revised (DEF-012), independently re-reviewed and merged by the owner.*

## 14. Post-merge verification and documentation publication

Date 2026-12-09. Scope: verify the merged baseline, reconcile this documentation package, and publish it as a documentation-only draft PR. Not M1. No production code, test, dependency, schema, configuration or CI change; no database access; no paid calls.

Evidence sources are kept apart below. **[GH]** = GitHub API and git objects (independently checkable by anyone with read access). **[IR]** = the owner's independent review. **[LOCAL]** = runs executed by Claude on the assessment machine (Windows 11 host, Linux container).

### 14.1 Review and acceptance record

| Item | Value | Source |
|---|---|---|
| Independent review of PR #9 (first pass) | CHANGES_REQUIRED: DOCX resource leak on reader initialization failure (DEF-012 obligation, §13.3) | [IR] |
| Correction | Commit `a7b94757423e85e14180fd44dc1126fc97ec37ea` ("Fix DOCX resource leak on reader initialization failure (DEF-012)"), 2 files: `StreamingDocumentProcessor.java`, `StreamingDocumentProcessorTest.java`. PR still 9 files on base `e13f165`. | [GH] |
| Independent review (re-review) | **APPROVED_FOR_MANUAL_MERGE_WITH_LIMITATIONS**, reviewed base `e13f1653365f9903e0e47b84ea81586a8ddd754e`, head `a7b94757423e85e14180fd44dc1126fc97ec37ea` | [IR] |
| Human acceptance | M0 and M0.1 **conditionally accepted**. Revised roadmap, technical decisions, finding allocations and documented limitations approved ([M0_HUMAN_REVIEW.md §4](M0_HUMAN_REVIEW.md)). Not finally closed. | Owner |

### 14.2 Merged baseline identity

| Check | Result | Source |
|---|---|---|
| PR #9 | **MERGED** 2026-12-09T18:27:38Z by the owner (manual merge, "Create a merge commit") | [GH] |
| Merge commit | `1d368d2be4114fdf94fb8d9ae44f7bc601f85506` | [GH] |
| Parents | 1st `e13f1653365f9903e0e47b84ea81586a8ddd754e` (reviewed base), 2nd `a7b94757423e85e14180fd44dc1126fc97ec37ea` (approved head) | [GH] |
| Tree | `1d368d2^{tree}` = `a7b9475^{tree}` = **`b5eff11166ff431c7a43ba9c4b0ac25674e69950`**: the merged source tree is byte-identical to the approved head. `git diff a7b9475 1d368d2` is empty. | [GH] |
| `origin/main` | `1d368d2` (no commit after the merge at verification time) | [GH] |
| Changed files vs base | Exactly the 9 accepted files (585 insertions, 152 deletions): `.env.example`, `EmbeddingConfig.java`, `DocumentChunk.java`, `DocumentProcessor.java`, `StreamingDocumentProcessor.java`, `DocumentIngestionRoute.java`, `DocumentProcessorTest.java`, `StreamingDocumentProcessorTest.java`, `puml/rag_diagram.puml` | [GH] |
| BOM corrections (ND-1) | No changed file starts with `EF BB BF`. `EmbeddingConfig.java` and `DocumentIngestionRoute.java` start with `package` at `1d368d2`. | [GH] |
| DEF-012 correction | Present unchanged in the merge (same tree as `a7b9475`) | [GH] |

**M1 starting baseline:** `main` @ `1d368d2be4114fdf94fb8d9ae44f7bc601f85506` (tree `b5eff11166ff431c7a43ba9c4b0ac25674e69950`). The documentation PR (§14.7) adds only `docs/`. Once it is merged, M1.1 branches from that docs merge commit, whose source tree outside `docs/` must still equal `b5eff11`.

### 14.3 Post-merge GitHub CI

| Run | Commit | Event | Result | Source |
|---|---|---|---|---|
| [48374075266](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48374075266) | `1d368d2` (`main`) | push | SUCCESS: job "Build Demo RAG Service" (checkout, JDK 21, `mvn -B package` in `demorag/`, dependency-graph submission) | [GH] |
| 48371381227 | `a7b9475` (PR #9) | pull_request | SUCCESS (same single job) | [GH] |

**Coverage limitation (TEST-004, unchanged):** the only workflow builds and tests `demorag` alone. The ingestion module, including all DEF-012 regression tests, has **no GitHub CI coverage**. Its only verification is the isolated local run in §14.4. Allocation unchanged: TEST-004a (minimal reactor CI) in M1.1.

### 14.4 Isolated Java 21 reactor verification of the merge commit [LOCAL]

Source: `git archive 1d368d2` extracted into an empty session scratch folder (no `.git`, no `.env`, no `input/`, `archive/` or `failure/` folders; checked from the archive listing). Command:

```bash
docker run --rm --network none \
  -v "<SCRATCH>/postmerge-1d368d2:/work" -v "<USER_HOME>/.m2:/root/.m2:ro" -w /work \
  maven:3.9.12-eclipse-temurin-21 \
  sh -c 'java -version; env | grep -iE "api_key|google|openai|gemini|database|jdbc"; \
         mvn -B -o -Dmaven.repo.local=/root/.m2/repository clean verify'
```

| Control | Evidence |
|---|---|
| Java 21 | Temurin 21.0.10+7, Maven 3.9.12 (image `maven:3.9.12-eclipse-temurin-21`, id `dde4eb343a1d`) |
| Offline Maven, read-only cache | `-o`; cache mounted `:ro` (container logs `Can not write to /root/.m2/...`) |
| No network | `--network none`, so no provider, registry or database egress is possible and no paid call can occur |
| No credentials | The `env` filter printed nothing: no key, provider or database variable in the container. `GOOGLE_API_KEY` was left unset, not empty (see §13.6 run 1). |
| No database | No database container was started. The ingestion context test logs `Connection to localhost:5432 refused` and still passes (TEST-003), so nothing was read or written. The legacy volume `document-streaming-ingestion-service_postgres_data` (created 2026-02-19) was neither mounted nor used, and no container references it. Only its metadata was read. |
| Side effect | The ingestion context test created an empty `input/` folder **in the scratch copy** (the Camel poller starts in tests, TEST-003). The real working tree was not used. |

**Result: BUILD SUCCESS** (`clean verify`, exit 0). Log: [evidence/logs/mvn-postmerge-1d368d2-jdk21.log](evidence/logs/mvn-postmerge-1d368d2-jdk21.log).

Per module, from Surefire XML (`target/surefire-reports/TEST-*.xml`):

| Module | Test class | Tests | Failures | Errors | Skipped |
|---|---|---|---|---|---|
| demorag | `DemoragApplicationTests` | 1 | 0 | 0 | 0 |
| **demorag total** | | **1** | 0 | 0 | 0 |
| ingestion | `DocumentIngestionServiceApplicationTests` | 1 | 0 | 0 | 0 |
| ingestion | `DocumentProcessorTest` | 2 | 0 | 0 | 0 |
| ingestion | `StreamingDocumentProcessorTest` | 13 | 0 | 0 | 0 |
| ingestion | `ChunkingServiceTest` | 8 | 0 | 0 | 0 |
| ingestion | `StreamingChunkingServiceTest` | 5 | 0 | 0 | 0 |
| **ingestion total** | | **29** | 0 | 0 | 0 |
| **Reactor total** | | **30** | 0 | 0 | 0 |

### 14.5 Test-count reconciliation (expected 30; corrective handoff reported 29)

| Step | demorag | ingestion | Total | Basis |
|---|---|---|---|---|
| PR #9 head `54813aa` (§13.6) | 1 | 19 (1 + 2 + 3 + 8 + 5) | 20 | [LOCAL] Surefire, step 1 |
| `a7b9475` adds | 0 | +10 | +10 | [GH] `git diff 54813aa a7b9475`: 10 added `@Test` methods, 0 removed, 0 renamed. No `@Disabled`, `@Nested`, parameterized or conditional tests; no Surefire includes/excludes in either POM. |
| Expected at merge | 1 | 29 | **30** | |
| Source at merge `1d368d2` | 1 | 29 | **30** | [GH] `git grep -c @Test`: 6 test classes, 1 + (1 + 2 + 13 + 8 + 5). Each has a Surefire report, so none went undiscovered. The only `<excludes>` blocks in the POMs are Lombok exclusions of `spring-boot-maven-plugin`, not Surefire filters. |
| Observed at merge `1d368d2` | 1 | 29 | **30** | [LOCAL] Surefire XML, §14.4 |

All ten DOCX regression tests are present in `TEST-com.learning.rag.processor.StreamingDocumentProcessorTest.xml` and passed, with no `<skipped>` elements: `docx_validContentIsReadableThroughReturnedReader`, `docx_malformedFileFailsConstructionAndReleasesFileHandle`, `docx_malformedFileClosesStreamWhenDocumentConstructionFails`, `docx_uncheckedDocumentConstructorFailureClosesStreamAndPreservesException`, `docx_checkedDocumentConstructorFailureClosesStreamAndPreservesException`, `docx_extractorConstructorFailureClosesDocumentAndStream`, `docx_textExtractionFailureClosesExtractorDocumentAndStream`, `docx_cleanupFailurePreservesOriginalFailureAndKeepsClosingRemainingResources`, `docx_returnedReaderOwnsResourcesUntilClosed`, `docx_readerCloseClosesAllResourcesEvenWhenOneCloseFails`. The three earlier tests (`getDocumentReader_readsMarkdownFilesAsUtf8Text`, `getDocumentReader_acceptsMarkdownExtensionAlias`, `getDocumentReader_stillReadsTxtFiles`) also ran.

**Cause of the discrepancy: a reporting error in the DEF-012 corrective handoff. No test was omitted.** The Surefire reports of that session's final passing run still exist in its scratch folder. Its `StreamingDocumentProcessor.java` and `StreamingDocumentProcessorTest.java` are byte-identical to `a7b9475` (blobs `daff7c6e…`, `373459a2…`). They show the same 1 + 29 = 30 tests, 0 failures, 0 errors, 0 skipped. The handoff reported Maven's ingestion-module line (`Tests run: 29`) as the reactor total, and the session's notes carried "ingestion 28". Neither number matches any run. The correct figures are **demorag 1, ingestion 29, total 30**.

### 14.6 Findings disposition after the merge

All **49** findings preserved; severities, classifications and allocations unchanged (2 Critical / 15 High / 24 Medium / 8 Low; M1.1 7, M1.2 10, M1.3 11, M1.4 12; 9 later). Nothing closed or reallocated. Notes added to `findings.json` (ref "M0 post-merge verification") and the register regenerated (generator re-verified byte-identical first; `findings.csv` unchanged because it carries no reconciliation notes).

| Finding | Post-merge disposition | Milestone |
|---|---|---|
| DEF-001 | Corrective part (BOM removal, ND-1) **merged and verified** at `1d368d2`; root JDK 21 `clean verify` passes. Preventive part open; finding not closed. | M1.1 |
| DEF-012 | DOCX failure-path leak **corrected** (`a7b9475`) and covered by 10 executed tests. **Open:** the same pattern in `getXlsxReader` (XLSX resource management), plus the finding's original scope (job records, classification, retry). | M1.2 |
| ARCH-002 (new observation) | POI 5.2.5 OOXML **writing** fails with the pinned `commons-compress` 1.24.0 (`NoSuchMethodError: ZipArchiveOutputStream.putArchiveEntry(ZipArchiveEntry)`), seen while building DOCX test fixtures. Tests now build fixtures with `java.util.zip`. Production only reads OOXML; no affected production path is known. Recorded under ARCH-002, aligned with SEC-004b. **Human decision:** register it as a separate finding or keep it as an ARCH-002 note. | M1.4 |
| TEST-004 | Post-merge CI covers `demorag` only (§14.3) | M1.1 (a), M1.4 (b) |
| DEF-002, DEF-004 | Unchanged. The schema init (HNSW on `vector(3072)`) and the vector-index decision (HD-01: halfvec HNSW + exact cosine rerank) stay M1.1. The entity is now `vector(3072)` on `main` (partial DEF-004). The legacy volume is still uninspected (ND-3). | M1.1 |
| SEC-006 | Unchanged. `.env.example` is now on `main` with the public default `rag_password`. SEC-006a (no default password incl. this placeholder, tests never load `.env`, compose binds 127.0.0.1) M1.1; SEC-006b M1.4. | M1.1 / M1.4 |
| SEC-002, SEC-004 (a/b), TEST-003, all others | Unchanged | as allocated |

### 14.7 Limitations (not claimed as done)

- **Native Windows:** every JDK 21 verification ran in a Linux container. The DEF-012 tests prove the streams are closed. They do not prove that Windows releases the file handle so Camel can move a corrupt DOCX to `failure/`. Native Windows runs of the build and route were not performed.
- **GitHub CI:** the ingestion module is not built or tested in CI (TEST-004).
- **Real providers:** no real embedding or chat provider was called (HD-16 not authorised). Retrieval quality and provider behaviour after the merge are unverified.
- **Database:** no schema, migration or ANN index verification on the merged baseline. DEF-002/DEF-004 remain as recorded in M0.
- **Frontend:** not rebuilt or retested after the merge (unchanged by PR #9).
- **XLSX:** the resource-management obligation (DEF-012) is still open.
- **Independent verification:** §14.4 and §14.5 are Claude-executed. The reviewer can reproduce them from §14.4 and Appendix A.

### 14.8 Documentation publication

Package reconciled in place (not regenerated): this section; M0_HUMAN_REVIEW §4/§5; M0 README status; M1 plan baseline notes; BUILD_AND_TEST_BASELINE §3; findings register notes; evidence README and the new post-merge log. Publication review repeated: no secrets (the only credential-like values are the public `rag_password` default and the throw-away `m0_disposable` harness values), no personal data beyond the public repository owner, no local absolute paths (placeholders only), no `knowledgebase/` or third-party document content, no runtime data or database exports. Published on branch `docs/m0-assessment` from `1d368d2` as a documentation-only **draft** PR; see the PR description for its base and head. `BLOG.md`, the untracked `knowledgebase/` files (including third-party cheat-sheet PDFs) and all `.env` files stay local (ND-2, HD-03).

### 14.9 Status

**POST_MERGE_VERIFIED; DOCUMENTATION_PR_IN_REVIEW.** M0/M0.1 stay conditionally accepted, not finally closed. Remaining gates: [M0_HUMAN_REVIEW.md §5](M0_HUMAN_REVIEW.md). M1 not started.

*Superseded by §15: PR #10 was approved and merged by the owner.*

## 15. Documentation merge verification and conditional closure

Date 2026-12-09. Scope: verify the merge of documentation PR #10 and record conditional M0/M0.1 closure. Not M1. No source, test, dependency, schema, configuration or CI change; no database access; no paid calls. Source markers as in §14.

### 15.1 Owner decisions

As recorded in [M0_HUMAN_REVIEW.md §4.2](M0_HUMAN_REVIEW.md):
- Post-merge verification and the 30-test reconciliation accepted.
- PR #10 APPROVED_FOR_MANUAL_MERGE_WITH_LIMITATIONS at head `a1e2876`.
- The POI/Commons Compress observation stays under ARCH-002 (M1.4, with SEC-004b). No separate finding.
- All findings, allocations, obligations, decisions, the roadmap, the legacy volume and the 3072-dimensional embeddings are preserved.

### 15.2 Merge verification [GH]

| Check | Result |
|---|---|
| PR #10 | **MERGED** 2026-12-09T18:46:31Z by the owner (manual) |
| Merge commit | `10da7e9dfb35a229c164835b7ad10b7ef6863729`; parents `1d368d2be4114fdf94fb8d9ae44f7bc601f85506` (base) and `a1e2876ca72a3e8bf20ff72a67d16f08f3de0845` (reviewed head) |
| Tree | `10da7e9^{tree}` = `a1e2876^{tree}` = `ac85e58043f87a79b88ddfdc320300946466dea4`: the merged content is exactly the reviewed head |
| Scope | 78 files changed against `1d368d2`, all under `docs/`. Outside `docs/` the tree equals `1d368d2`: module trees `document-streaming-ingestion-service` `c3e05e0…` and `demorag` `f1efca2…` are unchanged. The accepted implementation baseline (`b5eff11` source content) is preserved. |
| Exclusions | `BLOG.md`, the untracked `knowledgebase/` files (including third-party cheat-sheet PDFs) and the `.env` files are not in the tree. They remain local and untracked. |
| CI | [Run 48377908866](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48377908866) on `10da7e9` (push): SUCCESS, job "Build Demo RAG Service" only (TEST-004 limitation unchanged). |

**No new Maven run.** The source tree is byte-identical to `1d368d2`, which was verified in §14.4 (demorag 1, ingestion 29, 30 in total). A documentation-only merge cannot change that result.

### 15.3 Conditional closure

| Gate ([M0_HUMAN_REVIEW.md §5](M0_HUMAN_REVIEW.md)) | Status |
|---|---|
| 1 Independent review of PR #9 | Done |
| 2 Manual merge of PR #9 (`1d368d2`) | Done |
| 3 Post-merge verification (30 tests) | Done, accepted by the owner |
| 4 Documentation PR #10 reviewed and merged (`10da7e9`) | Done |
| 5 Owner's final closure record | **Open** at the time of this record; **done** afterwards, see §15.4 |

**M0/M0.1 status: CONDITIONALLY_CLOSED.** Every verification and publication gate is complete. Final closure needs only the owner's record in M0_HUMAN_REVIEW §5.

The conditions carried forward, unchanged:
- All 49 findings stay open at their approved milestones (M1.1 7, M1.2 10, M1.3 11, M1.4 12; 9 later), including:
  - DEF-001 preventive controls (M1.1)
  - DEF-002/DEF-004 database initialisation and vector index (M1.1, HD-01)
  - SEC-006a (M1.1) and SEC-006b (M1.4)
  - the DEF-012 XLSX resource-management obligation (M1.2)
  - ARCH-002 including the POI/Commons Compress observation (M1.4, with SEC-004b)
  - TEST-004a minimal reactor CI (M1.1)
- The deferred HD decisions remain open at their gates.
- The limitations in §14.7 still apply: no native Windows, real-provider, database/index, frontend or ingestion-CI verification.

**M1 starting baseline:** `main` @ `10da7e9dfb35a229c164835b7ad10b7ef6863729`. Its source is identical to the verified implementation baseline `1d368d2`, plus `docs/`. If this closure record is merged, M1.1 starts from that later docs-only merge commit, whose tree outside `docs/` must still equal `1d368d2`. M1.1 needs separate authorisation. *(Superseded by §15.4: the closure record was merged as `1187851`, which is the M1.1 starting baseline.)*

### 15.4 Final closure and M1.1 baseline (recorded in the M1.1-A documentation update)

- Closure record PR #11: reviewed head `afe57f27da1dff6973e1779191afd16664064c5e`, merged manually by the owner as `1187851884546f312e4712574e4be4e9be4c3f6f` (2026-12-09T19:14:17Z). Tree `8078198588237f6910ad5474fba4dbe7b2be06f4`; outside `docs/` identical to `1d368d2`.
- Post-merge CI: [run 48383476724](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48383476724), SUCCESS (demorag job only).
- Gate 5: the owner's final acknowledgment is recorded in [M0_HUMAN_REVIEW.md §4.3](M0_HUMAN_REVIEW.md). **M0/M0.1 status: CONDITIONALLY_CLOSED**, with the conditions in §15.3 carried forward unchanged.
- **M1.1 starting baseline:** `main` @ `1187851`. The M1.1 detailed plan was approved on 2026-12-09; execution and evidence for its first package are in [docs/milestones/M1.1](../M1.1/README.md).

---

## Appendix A — Reproducible JDK 21 build (isolated)

```bash
# From a COPY of the repository that contains no .env and no input/ folders:
docker run --rm \
  -v "<COPY>:/src" -v "$HOME/.m2/repository:/m2ro:ro" -w /src \
  maven:3.9.12-eclipse-temurin-21 \
  mvn -B -ntp -Dmaven.repo.local=/tmp/m2 -Dmaven.repo.local.tail=/m2ro clean test
```

M0.1 results: `cc3a174` PASS (1 / 14); `252264c` PASS (1 / 1); working tree FAIL (`illegal character: '﻿'` at `EmbeddingConfig.java:[1,1]`, `DocumentIngestionRoute.java:[1,1]`); BOM-stripped working tree PASS (1 / 19). Logs were kept in the session scratch area (not committed). Rerun the command above to reproduce.
