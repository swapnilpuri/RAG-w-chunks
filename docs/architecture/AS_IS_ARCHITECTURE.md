# As-Is Architecture (EXISTING)

> **Status:** M0 deliverable — describes the **existing** system as verified in M0 (`cleanup/blog-prep` @ `cc3a174` + working tree). Nothing here is proposed. Diagrams: `diagrams/01-*` to `diagrams/04-*` (all titled **EXISTING**).

## 1. System context — [01-existing-system-context.puml](diagrams/01-existing-system-context.puml)

One user (developer/learner) drops files into a local folder and asks questions in a browser. Two Spring Boot services share one PostgreSQL/pgvector database. Google Gemini provides embeddings (`gemini-embedding-001`, 3072 dims) and chat (`gemini-2.5-flash`). No identity provider, no observability backend, no object storage.

## 2. Containers — [02-existing-containers.puml](diagrams/02-existing-containers.puml)

| Container | Technology | Responsibility | Talks to |
|---|---|---|---|
| chat-ui | Angular 20.3.6, port 4200 | Single chat screen; `POST /api/rag/v1/ask {query}` | demorag (`environment.apiUrl` = `http://localhost:8081` in both environment files) |
| demorag | Spring Boot 3.5.6, Spring AI 1.1.0-M3, port 8081 | Query embedding, vector search (JDBC), context building, generation; debug endpoints | PostgreSQL, Gemini |
| document-streaming-ingestion-service | Spring Boot 3.5.6, Camel 4.2.0, PDFBox 3.0.0, POI 5.2.5 | Poll folder, extract, chunk, embed, persist | File system, PostgreSQL, Gemini |
| PostgreSQL + pgvector | `ankane/pgvector:latest` (PG 15.4, pgvector 0.5.1) | `documents`, `document_chunks(embedding vector(3072))` | — |
| File system | `input/`, `input/inprogress/`, `archive/`, `failure/` | Ingestion queue and outcome folders | ingestion |

Schema ownership: `init.sql` in the ingestion module; demorag reads the same tables by raw SQL. There is no shared library and no migration tool.

## 3. Ingestion sequence — [03-existing-ingestion-sequence.puml](diagrams/03-existing-ingestion-sequence.puml)

1. Camel polls `input/` (`DocumentIngestionRoute`), `preMove` to `inprogress/` (leaves a copy in `inprogress/.camel` — DEF-011).
2. `StreamingIngestionService.ingestDocumentStreaming` checks `existsByFilename` → duplicate fails the file (DEF-010).
3. Insert `documents` row (status PROCESSING).
4. `StreamingDocumentProcessor` opens a reader per type (PDF page-by-page; DOCX/XLSX materialised — PERF-003).
5. `StreamingChunkingService.streamChunks` emits 1000-char chunks with 200 overlap (lost when a buffer yields several chunks — DEF-005).
6. For each chunk: `EmbeddingService` → Gemini `embedContent` (one HTTP call per chunk, `?key=` URL — PERF-001, SEC-006) → insert `document_chunks`.
7. The per-chunk `REQUIRES_NEW` is self-invoked so it never applies: the whole document is one transaction (DEF-008). Any failure rolls back everything; the file goes to `failure/`.
8. On success: status COMPLETED with `total_chunks` (0 is accepted — DEF-009); file moves to `archive/`.

## 4. Query sequence — [04-existing-query-sequence.puml](diagrams/04-existing-query-sequence.puml)

1. `RagController` receives `GET /ask?query=` (default "What is RAG?"), `GET /ask-enhanced`, or `POST /ask {query, enhanced}`.
2. **Basic** (`RagService`): embed query → `ChunkRetrievalService` SQL `ORDER BY embedding <#> :q LIMIT topK` → similarity = −distance → filter ≥ threshold → group by document → prompt from `system-prompt-template.st` → Gemini chat.
3. **Enhanced** (`EnhancedRagService`): topK×2, threshold 0.3, for each hit fetch N−1/N+1 individually (PERF-002), deduplicate, sort by document/index, truncate at 8000 chars — which can drop higher-ranked hits (DEF-015).
4. Any exception in embedding or retrieval is caught → empty list → treated as "no context" → **a second LLM call** with the raw query in an instruction prompt (DEF-013, DEF-014).
5. Response: untyped `Map` with `query`, `response`, `processingTimeMs`, `service` (+ `features` for enhanced); no citations or scores (DEF-019). Chat failure → 500 with exception message (SEC-009).

## 5. Cross-cutting

| Concern | Today |
|---|---|
| Security | None (SEC-001/002); CORS for one origin (SEC-010) |
| Observability | Logs (DEBUG, include content — SEC-003); `processingTimeMs` in response |
| Configuration | Properties + `.env` via spring-dotenv; several ignored keys (DEF-021) |
| Testing | 1 + 14 tests at HEAD; UI tests failing; CI covers demorag on main only |
| Deployment | Local only: run services from IDE/Maven, DB by compose |

## 6. Existing diagrams in `puml/`

`puml/rag_diagram.puml` (uncommitted edit), `puml/SequenceDiagram.puml`, `puml/RAG_from_Scratch.png.puml` and the per-service folders remain the author's originals and were **not modified**. DOC-003 lists where they differ from the verified behaviour (e.g. a `QueryService` component that does not exist; diagrams assume a working HNSW index).
