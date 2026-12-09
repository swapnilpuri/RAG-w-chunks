# Existing Capability Assessment

> **Status:** M0 deliverable — PROPOSED, pending human review. Source of truth: [CAPABILITY_REGISTER.md](../requirements/CAPABILITY_REGISTER.md) / `capabilities.json`. Verification method and limits: [BUILD_AND_TEST_BASELINE.md](BUILD_AND_TEST_BASELINE.md).

## 1. Summary

| Status | Count | Meaning |
|---|---|---|
| IMPLEMENTED_AND_VERIFIED | 15 | Behaviour observed by running the code in M0 (tests or harness). |
| IMPLEMENTED_NOT_VERIFIED | 10 | Code exists; not exercised in M0 (usually needs a live provider or real binary documents). |
| PARTIALLY_IMPLEMENTED | 9 | Works only in part, or works with a confirmed defect. |
| DOCUMENTED_ONLY | 2 | Described in docs/README but no implementation. |
| NOT_IMPLEMENTED | 5 | Absent. |
| BLOCKED | 1 | Cannot be verified without an authorization (paid calls, HD-16). |
| **Total** | **42** | |

## 2. What works today (preserve in M1)

Verified working and to be preserved through the corrective milestone:

- Folder-polling ingestion with archive/failure routing and all-or-nothing persistence per document (CAP-EX-001, -010, -012, -013).
- TXT/Markdown extraction, streaming chunk generation with boundary-aware splitting (CAP-EX-005, -006, -007) — overlap behaviour must be fixed (DEF-005).
- Duplicate-filename rejection before any embedding call (CAP-EX-011) — semantics to be revisited under HD-05.
- Basic and Enhanced Vector RAG pipelines with correct similarity sign for unit vectors (CAP-EX-018, -019) — context assembly to be fixed (DEF-015, DEF-016).
- Prompt grounding through a system prompt (CAP-EX-022).
- REST API shapes used by the Angular UI (CAP-EX-026) — keep `POST /api/rag/v1/ask {query}` backward compatible (HD-06).
- Synthetic corpus and 12 evaluation questions (CAP-EX-032, -033) — the seed for M3/M4 evaluation.

## 3. What is broken or partial

- The database cannot be initialised from the repository as-is (CAP-EX-015/-016, DEF-002) and the working tree does not compile (DEF-001).
- Streaming overlap is lost in most chunks of large documents (CAP-EX-008, DEF-005).
- Failures are reported as “no information” and still trigger paid LLM calls (CAP-EX-024/-027, DEF-013, DEF-014).
- No citations in responses (CAP-EX-025), no authentication (CAP-EX-040), CI covers one module (CAP-EX-036).

## 4. Capability table

| ID | Capability | Status | Evidence | Findings |
|---|---|---|---|---|
| CAP-EX-001 | Folder-polling ingestion (Apache Camel) | IMPLEMENTED_AND_VERIFIED | Harness: file → archive, rows created (m0-ingestion-harness.log). DocumentIngestionRoute.java:86-99 | DEF-011, DEF-012 |
| CAP-EX-005 | TXT/Markdown extraction | IMPLEMENTED_AND_VERIFIED | Working tree only (uncommitted): unit tests pass in BOM-stripped scratch copy; harness ingested .md. Not present at HEAD cc3a174. | DEF-001, DEF-020 |
| CAP-EX-006 | Streaming chunk generation | IMPLEMENTED_AND_VERIFIED | Unit tests + probe. StreamingChunkingService.java:23-82 | DEF-005, DEF-006 |
| CAP-EX-007 | Boundary-aware splitting (sentence/paragraph/whitespace, 100-char lookback) | IMPLEMENTED_AND_VERIFIED | Probe + existing tests. StreamingChunkingService.java:87-120 | DEF-007 |
| CAP-EX-010 | Document/chunk persistence with pgvector | IMPLEMENTED_AND_VERIFIED | Harness: 3072-dim vectors stored, UUID ids, FK cascade. | DEF-008 |
| CAP-EX-011 | Duplicate filename rejection | IMPLEMENTED_AND_VERIFIED | Harness duplicateFilenameIsRejected. | DEF-010 |
| CAP-EX-012 | Archive/failure routing | IMPLEMENTED_AND_VERIFIED | Harness; leaves extra .camel copies. | DEF-011 |
| CAP-EX-013 | All-or-nothing document ingestion | IMPLEMENTED_AND_VERIFIED | Harness mid-document failure: no partial rows (accidental, via single transaction). | DEF-008 |
| CAP-EX-018 | Basic Vector RAG (top-K, threshold, grouped context) | IMPLEMENTED_AND_VERIFIED | Harness against disposable DB with synthetic vectors and mocked models. | DEF-013, DEF-014, DEF-016 |
| CAP-EX-019 | Enhanced Vector RAG (adjacent chunks) | IMPLEMENTED_AND_VERIFIED | Harness; evidence displacement observed. | DEF-015, PERF-002 |
| CAP-EX-022 | Prompt grounding via system prompt | IMPLEMENTED_AND_VERIFIED | Rendered prompt captured (stray '$'); grounding effectiveness BLOCKED (needs live model). | DEF-018, SEC-008 |
| CAP-EX-026 | REST API: GET/POST /api/rag/v1/ask, GET /ask-enhanced, GET /health | IMPLEMENTED_AND_VERIFIED | Harness httpContracts. | DEF-019, SEC-001 |
| CAP-EX-028 | Debug endpoints | IMPLEMENTED_AND_VERIFIED | GET /api/debug/config verified; others static. | SEC-002 |
| CAP-EX-032 | Synthetic corpus (5 Markdown documents) | IMPLEMENTED_AND_VERIFIED | Files present; ingested in harness. | DEF-020 |
| CAP-EX-033 | Evaluation questions and expected sources (12 items) | IMPLEMENTED_AND_VERIFIED | Parsed (utf-8-sig); all expected_sources resolve to corpus files. | DEF-020, TEST-005 |
| CAP-EX-002 | PDF text extraction (page-by-page reader) | IMPLEMENTED_NOT_VERIFIED | Corrupt-PDF failure path verified; successful PDF extraction not executed in M0. StreamingDocumentProcessor.java:62-132 | PERF-003 |
| CAP-EX-003 | DOCX text extraction | IMPLEMENTED_NOT_VERIFIED | Static only. StreamingDocumentProcessor.java:67-72,134-159 (HEAD version closed the document before reading; fixed in uncommitted working tree) | PERF-003 |
| CAP-EX-004 | XLSX text extraction | IMPLEMENTED_NOT_VERIFIED | Static only; local failure/ folder contains two XLSX files from earlier user runs (cause unknown). StreamingDocumentProcessor.java:74-78,161-245 | PERF-003 |
| CAP-EX-009 | Gemini document embeddings (ingestion) | IMPLEMENTED_NOT_VERIFIED | Live call BLOCKED (no paid-call authorization); mocked in harness. EmbeddingService.java:42-158 | PERF-001, SEC-006 |
| CAP-EX-014 | Embedding retry with linear backoff | IMPLEMENTED_NOT_VERIFIED | Static. EmbeddingService.java:58-85 | PERF-001 |
| CAP-EX-017 | Query embedding (demorag) | IMPLEMENTED_NOT_VERIFIED | Mocked in harness; live call BLOCKED. | ARCH-003 |
| CAP-EX-020 | Chunk deduplication | IMPLEMENTED_NOT_VERIFIED | Static (no duplicate scenario in harness). EnhancedRagService.java:171-180 | - |
| CAP-EX-023 | Grounded answer generation (Gemini 2.5 Flash) | IMPLEMENTED_NOT_VERIFIED | Live generation BLOCKED; mocked. | PERF-004 |
| CAP-EX-029 | Angular chat UI (send, loading, error, history list) | IMPLEMENTED_NOT_VERIFIED | Production build passes; served locally; unit tests fail; not exercised against a live backend. | TEST-001, DEF-022 |
| CAP-EX-037 | Architecture diagrams (PlantUML) | IMPLEMENTED_NOT_VERIFIED | Not rendered (PlantUML unavailable); partially stale. | DOC-003 |
| CAP-EX-008 | Chunk overlap (streaming) | PARTIALLY_IMPLEMENTED | Overlap lost on 28/30 boundaries (probe); stored overlap 0 (harness). | DEF-005, DEF-006 |
| CAP-EX-015 | Schema initialization (init.sql) | PARTIALLY_IMPLEMENTED | Tables created; index creation fails; container exits on first boot. | DEF-002, ARCH-001 |
| CAP-EX-016 | HNSW vector index | PARTIALLY_IMPLEMENTED | DDL present but cannot be created at 3072 dims (pgvector 0.5.1 and 1.0.0). | DEF-002 |
| CAP-EX-021 | Context length constraint (Enhanced, 8000 chars) | PARTIALLY_IMPLEMENTED | Harness: enforced but displaces top evidence; Basic has none. | DEF-015, DEF-016 |
| CAP-EX-024 | Unanswerable-query handling | PARTIALLY_IMPLEMENTED | Harness: abstention via extra LLM call; conflated with errors. | DEF-013, DEF-014 |
| CAP-EX-027 | Error responses | PARTIALLY_IMPLEMENTED | 500 with raw message for generation failure; 200 for retrieval failures. | DEF-013, SEC-009 |
| CAP-EX-035 | Local DB via Docker Compose | PARTIALLY_IMPLEMENTED | Image runs; init fails (DEF-002). | ARCH-001 |
| CAP-EX-036 | CI build | PARTIALLY_IMPLEMENTED | demorag only (static). | TEST-004 |
| CAP-EX-041 | Observability (logs, processingTimeMs) | PARTIALLY_IMPLEMENTED | Logs and processingTimeMs only; no actuator/metrics/tracing. | ARCH-004 |
| CAP-EX-034 | Evaluation runner | DOCUMENTED_ONLY | README/BLOG describe evaluation; no executable runner. | TEST-005 |
| CAP-EX-038 | Reranking | DOCUMENTED_ONLY | `rag.retrieval.enable-reranking=false` flag with no implementation. | DEF-021 |
| CAP-EX-025 | Source attribution in API responses | NOT_IMPLEMENTED | API returns no sources; only 'Source: filename' headers inside the prompt. | DEF-019 |
| CAP-EX-030 | Enhanced mode selection in UI | NOT_IMPLEMENTED | chat.ts:37 | DEF-022 |
| CAP-EX-031 | Conversation-aware retrieval | NOT_IMPLEMENTED | History not sent to backend. | DEF-022 |
| CAP-EX-039 | Streaming responses to client | NOT_IMPLEMENTED | Server blocks on stream(). | PERF-004 |
| CAP-EX-040 | Authentication/authorization | NOT_IMPLEMENTED | No security dependency. | SEC-001 |
| CAP-EX-042 | Live end-to-end answer quality | BLOCKED | Requires paid Gemini calls; not authorized in M0. | - |

## 5. Why some capabilities stay unverified

- **Live Gemini embeddings and chat (CAP-EX-009, -017, -023, -042):** paid calls were not authorized. The harnesses replaced the providers with deterministic mocks, so pipeline logic was verified but model quality, normalization of real embeddings, latency and cost were not. Decision HD-16 can authorize a bounded live run.
- **PDF/DOCX/XLSX extraction (CAP-EX-002..004):** the repository samples are partly third-party documents (HD-03); M0 verified only the failure path (corrupt PDF). Successful binary-format extraction should be verified in M1.2 with small, project-owned fixture files.
- **Embedding retry (CAP-EX-014):** requires a provider fault injection; planned as an M1.2 test.
