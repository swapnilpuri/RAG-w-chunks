# Repository Inventory

> **Status:** M0 deliverable — PROPOSED, pending human review. Baseline: `cleanup/blog-prep` @ `cc3a174` + working tree. 114 tracked files.

## 1. Top level

| Path | Type | Purpose | Notes |
|---|---|---|---|
| `pom.xml` | Maven parent | Aggregates `demorag` and `document-streaming-ingestion-service`; Spring Boot 3.5.6 parent; Java 21 | No enforcer for JDK range (DEF-003). |
| `Readme.md`, `MAVEN_STRUCTURE.md` | Docs | Setup and structure | Some claims contradicted by verification (DOC-001). |
| `.github/workflows/maven.yml` | CI | Builds `demorag` only, on `main` only | TEST-004. |
| `puml/` | Diagrams | Existing PlantUML + rendered PNG/SVG | Partly stale (DOC-003). Uncommitted edit to `rag_diagram.puml`. |
| `rag_service.png`, `document_streaming_ingestion.png` | Images | Architecture pictures | |
| `.claude/settings.json` | Tool config | Agent permission allow-list (includes git add/commit/rm) | Personal configuration; not changed. |
| `BLOG.md` (untracked) | Draft | Blog post | User work; preserved. |

## 2. `document-streaming-ingestion-service/` (Spring Boot + Camel)

| Path | Role |
|---|---|
| `DocumentIngestionServiceApplication.java` | Entry point. |
| `route/DocumentIngestionRoute.java` | Camel file route: poll `input/`, `preMove` to `inprogress/`, process, move to `archive/` or `failure/`. Includes PDF/DOCX/XLSX(+TXT/MD uncommitted). DEF-011, DEF-012. Uncommitted BOM (DEF-001). |
| `processor/StreamingDocumentProcessor.java` | Page/paragraph/row readers producing text streams. PERF-003. |
| `processor/DocumentProcessor.java` | Older whole-document extractor (dead path in the streaming flow; ARCH-002). |
| `service/StreamingIngestionService.java` | Orchestrates read → chunk → embed → persist. Self-invoked `@Transactional(REQUIRES_NEW)` (DEF-008); stores absolute path (SEC-007); empty docs succeed (DEF-009). |
| `service/StreamingChunkingService.java` | Streaming chunker, 1000 chars / 200 overlap / 8192 buffer. Overlap loss (DEF-005), overlap-only tail (DEF-006), boundary issues (DEF-007). |
| `service/ChunkingService.java` | In-memory chunker (correct overlap). Used only by `IngestionService`. |
| `service/IngestionService.java` | Older non-streaming orchestration; not called by the route (the route calls only `StreamingIngestionService`, `DocumentIngestionRoute.java:47`) — ARCH-002. |
| `service/EmbeddingService.java` | OkHttp calls to Gemini `embedContent`, one call per chunk, key in URL, retry with linear backoff (PERF-001, SEC-006). |
| `config/EmbeddingConfig.java` | Embedding settings (uncommitted BOM). |
| `config/HibernateConfig.java`, `config/PGVectorType.java` | Custom Hibernate type for `vector`. |
| `entity/Document.java`, `entity/DocumentChunk.java` | JPA entities. Committed `vector(768)`, uncommitted `vector(3072)` (DEF-004). |
| `repository/*` | Spring Data repositories. |
| `resources/application.properties` | DB, embedding, folders; `show-sql=true` (SEC-003). |
| `init.sql` | Schema: `documents` (`UNIQUE(filename)`), `document_chunks` (`vector(3072)`), HNSW index that fails (DEF-002). |
| `docker-compose.yaml` | `ankane/pgvector:latest`, default credentials, port on all interfaces (ARCH-001, SEC-006). |
| `pgsql_reference.txt` | Notes. |
| `knowledgebase/` | 4 tracked + 12 untracked sample documents, including third-party cheat sheets (SEC-007, HD-03). |
| `src/test/...` | Context test, `ChunkingServiceTest` (8), `StreamingChunkingServiceTest` (5, one tautological — TEST-002), untracked processor tests (5). |

## 3. `demorag/` (Spring Boot + Spring AI query service)

| Path | Role |
|---|---|
| `controller/RagController.java` | `GET /api/rag/v1/ask` (default query "What is RAG?"), `GET /ask-enhanced`, `POST /ask` (`enhanced` flag as string), `GET /health` (static). DEF-019, SEC-009. |
| `controller/RagController.javaold` | Dead file (ARCH-002). |
| `controller/DebugController.java` | `/api/debug/search`, `/add-test-document`, `/config` — unauthenticated (SEC-002). |
| `config/WebConfig.java` | CORS: POST `/api/rag/v1/ask` from `http://localhost:4200` only (SEC-010). |
| `config/Config.java`, `config/EmbeddingConfig.java` | Chat client and embedding beans. |
| `service/RagService.java` | Basic RAG: embed query → top-K → threshold → grouped context → Gemini. Error masking (DEF-013), extra LLM call (DEF-014), no budget (DEF-016). |
| `service/EnhancedRagService.java` | Adds ±1 adjacent chunks, topK×2, threshold 0.3, 8000-char budget. Evidence displacement (DEF-015), N+1 (PERF-002). |
| `service/ChunkRetrievalService.java`, `ChunkResult.java` | JDBC query with `<#>`; similarity = −distance (DEF-017). |
| `service/EmbeddingService.java` | Query embedding (separate from ingestion implementation — ARCH-003). |
| `resources/application.properties` | Model names, dimensions (line 47), threshold (55), chunking (71-73), DEBUG logging (80-86). |
| `resources/rag/system-prompt-template.st` | System prompt; stray `$` (DEF-018); prompt-injection exposure (SEC-008). |
| `compose.yaml` | Spring Boot docker-compose support file; contains only an empty `services:` key. |

## 4. `chat-ui/` (Angular 20.3.6)

| Path | Role |
|---|---|
| `src/app/app.ts`, `app.html`, `app.css` | Single chat screen: message list, input, loading and error state. |
| `src/app/services/chat.ts` | `POST {query}` to `${environment.apiUrl}/api/rag/v1/ask`; both environment files set `http://localhost:8081` and `environment.prod.ts` is not wired through `fileReplacements` (DEF-022). |
| `src/app/app.spec.ts` | 2 tests, both failing (TEST-001). |
| `src/environments/*` | Environment files (API URL not used by the service). |

## 5. `synthetic-data/`

| Path | Role |
|---|---|
| `documents/*.md` (5) | Synthetic corpus: payment gateway, loyalty, HR onboarding, architecture decisions, incident reports. UTF-8 BOMs (DEF-020). |
| `evaluation/questions.jsonl` (12), `expected-sources.json`, `eval-config.json` | Evaluation seed set; nothing executes it (TEST-005). |
| `scripts/*.md` | Prompts used to generate the data. |
| `README.md` | Describes an evaluation runner that does not exist (CAP-EX-034). |

## 6. Configuration and secrets inventory (names only)

| Location | Keys |
|---|---|
| `demorag/.env`, ingestion `.env` (git-ignored, local only) | `GOOGLE_API_KEY`, `DB_USERNAME`, `DB_PASSWORD` |
| ingestion `.env.example` (untracked) | Template with placeholder values |
| Git history | Scanned for API-key-shaped strings: none found. |

## 7. Absent

No `CLAUDE.md`/`AGENTS.md`/engineering standards (DOC-002); no Flyway/Liquibase (ARCH-001); no Dockerfiles for the services; no frontend CI; no evaluation runner; no observability stack.
