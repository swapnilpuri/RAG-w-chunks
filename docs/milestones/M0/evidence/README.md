# M0 Evidence

> **Step 1 (2026-12-09):** all files re-reviewed for publication (secrets, personal information, document content, local paths, third-party material); no further redaction needed and no file changed. See [M0_RECONCILIATION_REPORT.md §13.8](../M0_RECONCILIATION_REPORT.md#13-post-acceptance-reconciliation-baseline-step-1).

> **M0.1 note:** one URL-encoded local path (`m0-ingestion-harness.log`) and the OS user name in Spring Boot `started by …` lines (6 logs) had escaped redaction. They were replaced with `<M0_SCRATCH>` / `<USER>` in M0.1; no other content changed. All `logs/*.log` files are matched by the root `.gitignore` rule `*.log`; see [M0_RECONCILIATION_REPORT.md](../M0_RECONCILIATION_REPORT.md) §9 before publishing.

All evidence was produced on 2026-12-09 on the M0 assessment machine (Windows 11, JDK 25.0.2, Maven 3.9.12, Node 24.13.1, Docker 29.10.1). Builds ran on **copies** of the repository in a temporary scratch folder, except the first run listed below. Local absolute paths were redacted to `<REPO>`, `<M0_SCRATCH>` and `<USER_HOME>`. No secret values appear in these files. The two `m0_disposable` passwords in the harness sources belong to throw-away Docker containers that have since been removed.

## logs/

| File | What it shows |
|---|---|
| mvn-root-clean-test-jdk25.log | `mvn clean test` in the real working tree: demorag passes; ingestion fails to compile (`illegal character: '﻿'`) — DEF-001. |
| mvn-wt-jdk25.log | Same working tree with the two BOMs stripped (scratch copy): all modules pass (demorag 1 test, ingestion 19 tests). |
| mvn-head-jdk25.log | Clean export of `HEAD` (`cc3a174`): pass (demorag 1, ingestion 14). |
| mvn-main-jdk25.log | Clean export of `main` (`252264c`): pass (demorag 1, ingestion 1). |
| mvn-postmerge-1d368d2-jdk21.log | **Post-merge (2026-12-09):** `git archive` of merge commit `1d368d2`, run in `maven:3.9.12-eclipse-temurin-21` with `--network none`, offline Maven, a read-only cache and no credentials: `clean verify` passes (demorag 1, ingestion 29). Container paths only. The first line is the expected read-only-cache warning; the empty output after `java -version` is the credential-variable check. See [M0_RECONCILIATION_REPORT.md §14.4](../M0_RECONCILIATION_REPORT.md). |
| mvn-head-jdk27.log | `HEAD` on JDK 27: compile failure in Lombok/javac (`EndPosTable`) — DEF-003. |
| deps-demorag.txt, deps-ingestion.txt | `mvn dependency:list` output used for the OSV query. |
| osv-java.txt | OSV.dev querybatch results: 269 Maven artifacts, 26 with advisories — SEC-004. |
| npm-ci.log, ng-build.log, ng-test.log, npm-audit.json, ng-serve.log | Angular install, production build (pass), unit tests (2/2 fail — TEST-001), audit (57 vulnerable packages, 157 unique advisories; corrected in M0.1), dev server for the preview. |
| ankane-init.log | `ankane/pgvector:latest` with the repository `init.sql`: HNSW on `vector(3072)` fails, init aborts — DEF-002. |
| ankane-after-restart.log | After restart: tables exist, only primary-key/unique indexes. |
| ankane-explain.log | Query plan: sequential scan (no vector index). |
| c1-pgvector-pg17.log | pgvector 1.0.0 alternatives: vector(3072) HNSW/IVFFlat fail; halfvec(3072) expression HNSW, 1536/768 HNSW and binary quantization succeed; sign check of `<#>`; synthetic recall. |
| m0-ingestion-harness.log | Ingestion harness (mock embeddings, disposable DB): overlap loss, duplicate rejection, rollback, corrupt PDF, empty-file success, `.camel` copies, stored absolute paths. |
| m0-retrieval-harness.log | Retrieval harness (mock embeddings and chat model): similarity sign, context assembly, evidence displacement, error masking, extra LLM calls, HTTP behaviour, CORS. |

## harness/

Test classes written for M0 only and run in the scratch copy. They are **not** part of the application and were not added to the source tree.

| File | Purpose |
|---|---|
| M0ChunkingProbeTest.java | Chunker probes (overlap, CJK, whitespace, BOM). |
| M0IngestionHarnessIT.java | Spring Boot ingestion run against a disposable pgvector container; embedding service mocked. |
| M0RetrievalHarnessIT.java | demorag retrieval and API run against a disposable container; embedding and chat models mocked (no paid calls). |

## scripts/

| File | Purpose |
|---|---|
| osv.py | Sends Maven coordinates (group:artifact:version only) to the OSV.dev querybatch API. |
| c1.sql | pgvector index-alternative experiment (C1). |

## consistency-check.txt

Output of the register generator's cross-reference checks (finding ↔ requirement ↔ milestone ↔ acceptance). **Snapshot from the original M0 run.** Its severity, classification and M1 allocation counts predate the step-1 reconciliation (for example, M1.1 lists 5 findings there and 7 now). The current figures are in [M0_RECONCILIATION_REPORT.md §13.4 and §14.6](../M0_RECONCILIATION_REPORT.md).
