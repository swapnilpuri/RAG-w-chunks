# Build and Test Baseline

> **Status:** M0 deliverable — PROPOSED, pending human review. Every result below was observed during M0; evidence files are in [../milestones/M0/evidence/](../milestones/M0/evidence/README.md).

## 1. Repository state assessed

| Item | Value |
|---|---|
| Remote | `origin` = https://github.com/swapnilpuri/RAG-w-chunks.git |
| Checked-out branch | `cleanup/blog-prep` @ `cc3a174f3a60c73f576ee4db0b4aeb3a8ce08be5` (equal to `origin/cleanup/blog-prep`) |
| `main` | `252264cbc16e3af297997e5f3616360742eb2114` (equal to `origin/main`); the branch is 11 commits ahead |
| **M0.1 correction** | The local `origin/main` ref was stale. On GitHub, PR #8 (`cleanup/blog-prep` → `main`) was merged on 2026-12-09 05:08 UTC: remote `main` = `e13f1653365f9903e0e47b84ea81586a8ddd754e`, a merge commit whose tree is identical to `cc3a174`. See [M0_RECONCILIATION_REPORT.md](../milestones/M0/M0_RECONCILIATION_REPORT.md) §2. |
| Modified (uncommitted) | `EmbeddingConfig.java` (BOM + comment), `DocumentChunk.java` (`vector(768)` → `vector(3072)`), `DocumentProcessor.java` (TXT/MD), `StreamingDocumentProcessor.java` (MD + DOCX reader fix), `DocumentIngestionRoute.java` (BOM + TXT/MD include), `puml/rag_diagram.puml` |
| Untracked | `BLOG.md`, ingestion `.env.example`, 12 knowledge-base files, `src/test/.../processor/` tests |
| Local runtime folders (git-ignored) | `input/inprogress/.camel` (29 files), `archive` (6), `failure` (3) |
| `.env` files | Present in `demorag/` and the ingestion module (git-ignored). Key names only were read: `GOOGLE_API_KEY`, `DB_USERNAME`, `DB_PASSWORD`. Values were not read. |

The uncommitted changes were **preserved untouched**. All builds other than §3.1 ran on exported copies.

## 2. Environment

| Tool | Version used | Notes |
|---|---|---|
| OS | Windows 11 Home 10.0.26300 | |
| JDK | 25.0.2 (explicit `JAVA_HOME`) | Default `java` on PATH is JDK 27, which fails (DEF-003). No JDK 21 was available; the POM targets 21 (HD-02). |
| Maven | 3.9.12 (system) | Module `mvnw` wrappers exist; no root wrapper. |
| Node / npm | 24.13.1 | Angular CLI 20.3.x from the lockfile. |
| Chrome Headless | 158 | Karma runner. |
| Docker | 29.10.1 (Docker Desktop, started for M0) | Images pulled: `ankane/pgvector:latest` (PostgreSQL 15.4, pgvector 0.5.1, image created 2023-10-11), `pgvector/pgvector:pg17` (PostgreSQL 17.12, pgvector 1.0.0). |

## 3. Backend builds

Command for each: `mvn -B clean test` from the repository root with `JAVA_HOME` set to the JDK shown.

| # | Source tree | JDK | Result | Tests (demorag / ingestion) | Evidence |
|---|---|---|---|---|---|
| 3.1 | Real working tree (uncommitted changes) | 25 | **FAIL** — ingestion: `illegal character: '﻿'` in `EmbeddingConfig.java` and `DocumentIngestionRoute.java` (DEF-001) | 1 pass / not compiled | mvn-root-clean-test-jdk25.log |
| 3.2 | Copy of working tree with the two BOMs removed | 25 | PASS | 1 / 19 (context 1, DocumentProcessorTest 2, StreamingDocumentProcessorTest 3, ChunkingServiceTest 8, StreamingChunkingServiceTest 5) | mvn-wt-jdk25.log |
| 3.3 | Export of `HEAD` `cc3a174` | 25 | PASS | 1 / 14 (context 1, ChunkingServiceTest 8, StreamingChunkingServiceTest 5) | mvn-head-jdk25.log |
| 3.4 | Export of `main` `252264c` | 25 | PASS | 1 / 1 | mvn-main-jdk25.log |
| 3.5 | Export of `HEAD` | 27 | **FAIL** — `ExceptionInInitializerError: com.sun.tools.javac.tree.EndPosTable` (Lombok vs JDK 27) | — | mvn-head-jdk27.log |

Side effect to note: run 3.1 used `clean` in the real tree, which deleted and regenerated the git-ignored `target/` folders of both modules. No tracked or user-authored file changed.

Not run: the CI workflow itself (GitHub Actions builds only `demorag` on `main`, TEST-004); a JDK 21 build (no JDK 21 installed).

**M0.1 addition:** JDK 21 builds were run in M0.1 in the locally cached `maven:3.9.12-eclipse-temurin-21` container (Temurin 21.0.10) on scratch copies: `cc3a174` PASS (1 / 14 tests), `252264c` PASS (1 / 1), working tree FAIL (the same two BOM errors, DEF-001), BOM-stripped working tree PASS (1 / 19). See [M0_RECONCILIATION_REPORT.md](../milestones/M0/M0_RECONCILIATION_REPORT.md) §7.

**Post-merge addition (2026-12-09):** baseline PR #9 was merged as `1d368d2` (tree identical to the approved head `a7b9475`). `git archive 1d368d2` was verified in the same container with `--network none`, offline Maven, a read-only cache, no credentials and no database: `mvn -B -o clean verify` **PASS**, demorag 1 / ingestion **29** (context 1, DocumentProcessorTest 2, StreamingDocumentProcessorTest 13, ChunkingServiceTest 8, StreamingChunkingServiceTest 5), 30 in total, 0 failures, errors or skips. Log: `mvn-postmerge-1d368d2-jdk21.log`. GitHub CI on the merge passed, but it builds `demorag` only (TEST-004). No native Windows JDK 21 run. See [M0_RECONCILIATION_REPORT.md](../milestones/M0/M0_RECONCILIATION_REPORT.md) §14.

### Context-load tests

Both `@SpringBootTest` context tests passed without a database because of the local `.env`/defaults and lazy connections. In the ingestion module the test context **starts the real Camel file poller** against the configured folders (TEST-003).

## 4. Frontend (chat-ui)

Run on an exported copy: `npm ci`, `npx ng build`, `npx ng test --watch=false --browsers=ChromeHeadless`, `npm audit --json`.

| Step | Result | Evidence |
|---|---|---|
| npm ci | PASS | npm-ci.log |
| ng build (production) | PASS — initial bundle 299.34 kB | ng-build.log |
| ng test | **FAIL 2/2** — `NG0201: No provider found for _HttpClient`; title test expects `Hello, chat-ui` (`app.spec.ts:21`) — TEST-001 | ng-test.log |
| npm audit | 57 advisories (**M0.1 correction:** 57 vulnerable *packages*, 157 unique advisories; see [M0_RECONCILIATION_REPORT.md](../milestones/M0/M0_RECONCILIATION_REPORT.md) §5): 4 critical (cross-spawn, piscina, proxy-addr, tar), 36 high (including `@angular/core` 20.3.6), 16 moderate, 1 low — SEC-004 | npm-audit.json |
| Local preview | `npx ng serve --port 4300 --host 127.0.0.1` from the scratch copy → **http://127.0.0.1:4300** served HTTP 200, title `ChatUi`. Backend not running; the backend CORS policy allows only `http://localhost:4200` (SEC-010), so questions from 4300 would be rejected. | ng-serve.log |

## 5. Database

| Check | Result | Evidence |
|---|---|---|
| Repository `docker-compose.yaml` image (`ankane/pgvector:latest`) + `init.sql` | **FAIL** — `column cannot have more than 2000 dimensions for hnsw index` at `init.sql:34-36`; the entrypoint exits with code 3 (DEF-002). | ankane-init.log |
| Same container restarted | Starts; tables exist; only primary-key and `UNIQUE(filename)` indexes; vector queries use a sequential scan. | ankane-after-restart.log, ankane-explain.log |
| pgvector 1.0.0 alternatives | See [PROPOSED_TARGET_ARCHITECTURE.md §6](../architecture/PROPOSED_TARGET_ARCHITECTURE.md#6-vector-index-strategy-c1). | c1-pgvector-pg17.log |

All databases were disposable containers on `127.0.0.1` with throw-away credentials, removed after use (including their two anonymous volumes). No existing user database was touched.

## 6. Ingestion and retrieval verification

Live Gemini calls were **not** made (paid; not authorized — HD-16). Instead, Spring test harnesses replaced the embedding and chat models with deterministic mocks and ran the real services against a disposable database (see [evidence/README.md](../milestones/M0/evidence/README.md)). Results are summarized in [EXISTING_CAPABILITY_ASSESSMENT.md](EXISTING_CAPABILITY_ASSESSMENT.md) and each relevant finding.

What remains unverified because of this: real embedding quality and normalization, real answer quality, provider latency/limits, real token costs (CAP-EX-042, BLOCKED).

## 7. Reproducing the baseline

```bash
# 1. Export a clean tree (does not touch the working copy)
git archive HEAD | tar -x -C /path/to/scratch/head
# 2. Build with an explicit JDK 21–25
JAVA_HOME=/path/to/jdk-25 mvn -B -f /path/to/scratch/head/pom.xml clean test
# 3. Frontend
cd /path/to/scratch/head/chat-ui && npm ci && npx ng build && npx ng test --watch=false --browsers=ChromeHeadless
# 4. Disposable DB (expect DEF-002 with the current init.sql)
docker run -d --name m0-pg -e POSTGRES_PASSWORD=<throwaway> -p 127.0.0.1:55432:5432 \
  -v /path/to/scratch/head/document-streaming-ingestion-service/init.sql:/docker-entrypoint-initdb.d/init.sql:ro \
  ankane/pgvector:latest
docker logs m0-pg
```
