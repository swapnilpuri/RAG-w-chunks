# Capability Register

> **Status:** M0 deliverable — PROPOSED, pending human review. Generated from the M0 register data; edit the JSON/CSV source registers and regenerate rather than editing tables by hand.
> **Baseline:** branch `cleanup/blog-prep` @ `cc3a174` + uncommitted working tree (see BUILD_AND_TEST_BASELINE.md).

Existing capabilities (`CAP-EX-*`) carry the M0 classification; target capabilities are `NOT_IMPLEMENTED` until delivered. Classification vocabulary: IMPLEMENTED_AND_VERIFIED, IMPLEMENTED_NOT_VERIFIED, PARTIALLY_IMPLEMENTED, DOCUMENTED_ONLY, NOT_IMPLEMENTED, BLOCKED, NOT_APPLICABLE.

Machine-readable: [capabilities.json](capabilities.json).

## Existing capabilities

Status counts: BLOCKED 1, DOCUMENTED_ONLY 2, IMPLEMENTED_AND_VERIFIED 15, IMPLEMENTED_NOT_VERIFIED 10, NOT_IMPLEMENTED 5, PARTIALLY_IMPLEMENTED 9.

| ID | Capability | Status | Evidence | Findings | Requirements |
|---|---|---|---|---|---|
| CAP-EX-001 | Folder-polling ingestion (Apache Camel) | IMPLEMENTED_AND_VERIFIED | Harness: file → archive, rows created (m0-ingestion-harness.log). DocumentIngestionRoute.java:86-99 | DEF-011, DEF-012 | FR-KB-004 |
| CAP-EX-002 | PDF text extraction (page-by-page reader) | IMPLEMENTED_NOT_VERIFIED | Corrupt-PDF failure path verified; successful PDF extraction not executed in M0. StreamingDocumentProcessor.java:62-132 | PERF-003 | FR-KB-005 |
| CAP-EX-003 | DOCX text extraction | IMPLEMENTED_NOT_VERIFIED | Static only. StreamingDocumentProcessor.java:67-72,134-159 (HEAD version closed the document before reading; fixed in uncommitted working tree) | PERF-003 | — |
| CAP-EX-004 | XLSX text extraction | IMPLEMENTED_NOT_VERIFIED | Static only; local failure/ folder contains two XLSX files from earlier user runs (cause unknown). StreamingDocumentProcessor.java:74-78,161-245 | PERF-003 | — |
| CAP-EX-005 | TXT/Markdown extraction | IMPLEMENTED_AND_VERIFIED | Working tree only (uncommitted): unit tests pass in BOM-stripped scratch copy; harness ingested .md. Not present at HEAD cc3a174. | DEF-001, DEF-020 | — |
| CAP-EX-006 | Streaming chunk generation | IMPLEMENTED_AND_VERIFIED | Unit tests + probe. StreamingChunkingService.java:23-82 | DEF-005, DEF-006 | — |
| CAP-EX-007 | Boundary-aware splitting (sentence/paragraph/whitespace, 100-char lookback) | IMPLEMENTED_AND_VERIFIED | Probe + existing tests. StreamingChunkingService.java:87-120 | DEF-007 | FR-CHK-013 |
| CAP-EX-008 | Chunk overlap (streaming) | PARTIALLY_IMPLEMENTED | Overlap lost on 28/30 boundaries (probe); stored overlap 0 (harness). | DEF-005, DEF-006 | FR-CHK-002 |
| CAP-EX-009 | Gemini document embeddings (ingestion) | IMPLEMENTED_NOT_VERIFIED | Live call BLOCKED (no paid-call authorization); mocked in harness. EmbeddingService.java:42-158 | PERF-001, SEC-006 | — |
| CAP-EX-010 | Document/chunk persistence with pgvector | IMPLEMENTED_AND_VERIFIED | Harness: 3072-dim vectors stored, UUID ids, FK cascade. | DEF-008 | — |
| CAP-EX-011 | Duplicate filename rejection | IMPLEMENTED_AND_VERIFIED | Harness duplicateFilenameIsRejected. | DEF-010 | — |
| CAP-EX-012 | Archive/failure routing | IMPLEMENTED_AND_VERIFIED | Harness; leaves extra .camel copies. | DEF-011 | — |
| CAP-EX-013 | All-or-nothing document ingestion | IMPLEMENTED_AND_VERIFIED | Harness mid-document failure: no partial rows (accidental, via single transaction). | DEF-008 | — |
| CAP-EX-014 | Embedding retry with linear backoff | IMPLEMENTED_NOT_VERIFIED | Static. EmbeddingService.java:58-85 | PERF-001 | — |
| CAP-EX-015 | Schema initialization (init.sql) | PARTIALLY_IMPLEMENTED | Tables created; index creation fails; container exits on first boot. | DEF-002, ARCH-001 | — |
| CAP-EX-016 | HNSW vector index | PARTIALLY_IMPLEMENTED | DDL present but cannot be created at 3072 dims (pgvector 0.5.1 and 1.0.0). | DEF-002 | — |
| CAP-EX-017 | Query embedding (demorag) | IMPLEMENTED_NOT_VERIFIED | Mocked in harness; live call BLOCKED. | ARCH-003 | — |
| CAP-EX-018 | Basic Vector RAG (top-K, threshold, grouped context) | IMPLEMENTED_AND_VERIFIED | Harness against disposable DB with synthetic vectors and mocked models. | DEF-013, DEF-014, DEF-016 | FR-RET-001 |
| CAP-EX-019 | Enhanced Vector RAG (adjacent chunks) | IMPLEMENTED_AND_VERIFIED | Harness; evidence displacement observed. | DEF-015, PERF-002 | FR-RET-002 |
| CAP-EX-020 | Chunk deduplication | IMPLEMENTED_NOT_VERIFIED | Static (no duplicate scenario in harness). EnhancedRagService.java:171-180 | - | FR-QRY-014 |
| CAP-EX-021 | Context length constraint (Enhanced, 8000 chars) | PARTIALLY_IMPLEMENTED | Harness: enforced but displaces top evidence; Basic has none. | DEF-015, DEF-016 | FR-QRY-016 |
| CAP-EX-022 | Prompt grounding via system prompt | IMPLEMENTED_AND_VERIFIED | Rendered prompt captured (stray '$'); grounding effectiveness BLOCKED (needs live model). | DEF-018, SEC-008 | FR-CHAT-012 |
| CAP-EX-023 | Grounded answer generation (Gemini 2.5 Flash) | IMPLEMENTED_NOT_VERIFIED | Live generation BLOCKED; mocked. | PERF-004 | — |
| CAP-EX-024 | Unanswerable-query handling | PARTIALLY_IMPLEMENTED | Harness: abstention via extra LLM call; conflated with errors. | DEF-013, DEF-014 | FR-CHAT-014 |
| CAP-EX-025 | Source attribution in API responses | NOT_IMPLEMENTED | API returns no sources; only 'Source: filename' headers inside the prompt. | DEF-019 | — |
| CAP-EX-026 | REST API: GET/POST /api/rag/v1/ask, GET /ask-enhanced, GET /health | IMPLEMENTED_AND_VERIFIED | Harness httpContracts. | DEF-019, SEC-001 | — |
| CAP-EX-027 | Error responses | PARTIALLY_IMPLEMENTED | 500 with raw message for generation failure; 200 for retrieval failures. | DEF-013, SEC-009 | FR-CHAT-015 |
| CAP-EX-028 | Debug endpoints | IMPLEMENTED_AND_VERIFIED | GET /api/debug/config verified; others static. | SEC-002 | — |
| CAP-EX-029 | Angular chat UI (send, loading, error, history list) | IMPLEMENTED_NOT_VERIFIED | Production build passes; served locally; unit tests fail; not exercised against a live backend. | TEST-001, DEF-022 | FR-CHAT-016 |
| CAP-EX-030 | Enhanced mode selection in UI | NOT_IMPLEMENTED | chat.ts:37 | DEF-022 | — |
| CAP-EX-031 | Conversation-aware retrieval | NOT_IMPLEMENTED | History not sent to backend. | DEF-022 | — |
| CAP-EX-032 | Synthetic corpus (5 Markdown documents) | IMPLEMENTED_AND_VERIFIED | Files present; ingested in harness. | DEF-020 | — |
| CAP-EX-033 | Evaluation questions and expected sources (12 items) | IMPLEMENTED_AND_VERIFIED | Parsed (utf-8-sig); all expected_sources resolve to corpus files. | DEF-020, TEST-005 | FR-SYN-001 |
| CAP-EX-034 | Evaluation runner | DOCUMENTED_ONLY | README/BLOG describe evaluation; no executable runner. | TEST-005 | — |
| CAP-EX-035 | Local DB via Docker Compose | PARTIALLY_IMPLEMENTED | Image runs; init fails (DEF-002). | ARCH-001 | — |
| CAP-EX-036 | CI build | PARTIALLY_IMPLEMENTED | demorag only (static). | TEST-004 | — |
| CAP-EX-037 | Architecture diagrams (PlantUML) | IMPLEMENTED_NOT_VERIFIED | Not rendered (PlantUML unavailable); partially stale. | DOC-003 | — |
| CAP-EX-038 | Reranking | DOCUMENTED_ONLY | `rag.retrieval.enable-reranking=false` flag with no implementation. | DEF-021 | — |
| CAP-EX-039 | Streaming responses to client | NOT_IMPLEMENTED | Server blocks on stream(). | PERF-004 | — |
| CAP-EX-040 | Authentication/authorization | NOT_IMPLEMENTED | No security dependency. | SEC-001 | — |
| CAP-EX-041 | Observability (logs, processingTimeMs) | PARTIALLY_IMPLEMENTED | Logs and processingTimeMs only; no actuator/metrics/tracing. | ARCH-004 | — |
| CAP-EX-042 | Live end-to-end answer quality | BLOCKED | Requires paid Gemini calls; not authorized in M0. | - | — |

## Target capabilities

| ID | Capability | Status | Requirements | First milestone |
|---|---|---|---|---|
| CAP-KB-01 | Knowledge bases, collections and metadata | NOT_IMPLEMENTED | FR-KB-001, FR-KB-002, FR-KB-009 | M6.1 |
| CAP-KB-02 | Document upload, deletion and reprocessing | NOT_IMPLEMENTED | FR-KB-003, FR-KB-014, FR-KB-015 | M6.1 |
| CAP-KB-03 | Extended extraction (HTML, OCR, tables) | NOT_IMPLEMENTED | FR-KB-006, FR-KB-007, FR-KB-008 | M6.3 |
| CAP-KB-04 | Content identity, versioning and lineage | NOT_IMPLEMENTED | FR-KB-010, FR-KB-011, FR-KB-012, FR-KB-013, FR-KB-018 | M1.2 |
| CAP-KB-05 | Ingestion jobs, failure capture and recovery | NOT_IMPLEMENTED | FR-KB-016, FR-KB-017, FR-KB-020 | M1.2 |
| CAP-CHK-01 | Chunking strategies (fixed, recursive, semantic, sentence, token-aware) | NOT_IMPLEMENTED | FR-CHK-001, FR-CHK-003, FR-CHK-004, FR-CHK-005, FR-CHK-009 | M6.2 |
| CAP-CHK-02 | Structure-aware, parent-child and hierarchical chunking | NOT_IMPLEMENTED | FR-CHK-006, FR-CHK-007, FR-CHK-008 | M6.2 |
| CAP-CHK-03 | Chunking profiles, provenance and offsets | NOT_IMPLEMENTED | FR-CHK-010, FR-CHK-012, FR-CHK-014 | M3.1 |
| CAP-EMB-01 | Embedding provider adapters, batching and cache | NOT_IMPLEMENTED | FR-EMB-001, FR-EMB-002, FR-EMB-005, FR-EMB-007 | M7 |
| CAP-EMB-02 | Embedding profiles, dimensions and normalization | NOT_IMPLEMENTED | FR-EMB-003, FR-EMB-004, FR-EMB-006, FR-EMB-014 | M1.3 |
| CAP-EMB-03 | Vector indexes, exact/ANN search and re-embedding | NOT_IMPLEMENTED | FR-EMB-008, FR-EMB-009, FR-EMB-010 | M1.1 |
| CAP-EMB-04 | Embedding visualization | NOT_IMPLEMENTED | FR-EMB-013 | M7 |
| CAP-RET-01 | Strategy registry, dense retrieval and filters | NOT_IMPLEMENTED | FR-RET-003, FR-RET-009, FR-RET-020 | M3.1 |
| CAP-RET-02 | Sparse, BM25, hybrid retrieval and fusion | NOT_IMPLEMENTED | FR-RET-004, FR-RET-005, FR-RET-006, FR-QRY-009, FR-QRY-010 | M8 |
| CAP-RET-03 | Hierarchical and parent-child retrieval | NOT_IMPLEMENTED | FR-RET-007, FR-RET-008 | M9 |
| CAP-RET-04 | Adaptive and corrective RAG | NOT_IMPLEMENTED | FR-RET-015, FR-RET-016, FR-QRY-008, FR-CHAT-011 | M13 |
| CAP-RET-05 | Self-reflective and agentic RAG, answer verification | NOT_IMPLEMENTED | FR-RET-017, FR-RET-018, FR-CHAT-013 | M14 |
| CAP-RET-06 | Multimodal extension | NOT_IMPLEMENTED | FR-RET-019 | post-M19 |
| CAP-QRY-01 | Query transformation (rewrite, expand, decompose, multi-query, HyDE, step-back, contextualize) | NOT_IMPLEMENTED | FR-QRY-001, FR-QRY-002, FR-QRY-003, FR-QRY-004, FR-QRY-005, FR-QRY-006, FR-QRY-007 | M9 |
| CAP-QRY-02 | Reranking, MMR, compression, dynamic top-K | NOT_IMPLEMENTED | FR-QRY-011, FR-QRY-012, FR-QRY-013, FR-QRY-015 | M9 |
| CAP-KG-01 | Graph construction, extraction, resolution, provenance | NOT_IMPLEMENTED | FR-KG-001, FR-KG-002, FR-KG-003, FR-KG-004, FR-KG-007 | M10.1 |
| CAP-KG-02 | Graph RAG local/global/multi-hop, communities, safe text-to-Cypher | NOT_IMPLEMENTED | FR-RET-010, FR-RET-011, FR-RET-012, FR-KG-010, FR-KG-011, FR-KG-013 | M11 |
| CAP-KG-03 | Hybrid graph-vector(-lexical) retrieval | NOT_IMPLEMENTED | FR-RET-013, FR-RET-014, FR-KG-012 | M12 |
| CAP-KG-04 | Ontology, validation, versioning, consistency | NOT_IMPLEMENTED | FR-KG-005, FR-KG-006, FR-KG-008, FR-KG-009, FR-KG-016 | M10.2 |
| CAP-KG-05 | Graph visualization and impact analysis | NOT_IMPLEMENTED | FR-KG-014, FR-KG-015 | M10.1 |
| CAP-MDL-01 | Provider-independent model adapters and roles | NOT_IMPLEMENTED | FR-MDL-001, FR-MDL-002, FR-MDL-003, FR-MDL-004, FR-MDL-005, FR-MDL-006, FR-MDL-007 | M1.3 |
| CAP-MDL-02 | Model and prompt registry with versioning | NOT_IMPLEMENTED | FR-MDL-008, FR-MDL-009, FR-MDL-010, FR-MDL-011 | M3.1 |
| CAP-MDL-03 | Model lifecycle, fine-tuning, promotion and rollback | NOT_IMPLEMENTED | FR-EMB-012, FR-MDL-015, FR-MDL-016 | M15 |
| CAP-MDL-04 | Execution profiles, cloud authorization and budgets | NOT_IMPLEMENTED | FR-MDL-012, FR-MDL-013, FR-MDL-014, FR-ADM-003 | M1.4 |
| CAP-CHAT-01 | Chat with selectable pipelines, streaming, conversation context | NOT_IMPLEMENTED | FR-CHAT-001, FR-CHAT-005, FR-CHAT-006 | M3.1 |
| CAP-CHAT-02 | Citations, evidence inspection and score visualization | NOT_IMPLEMENTED | FR-CHAT-002, FR-CHAT-003, FR-CHAT-004 | M3.1 |
| CAP-CHAT-03 | Versioned pipelines and visual designer | NOT_IMPLEMENTED | FR-CHAT-007, FR-CHAT-008 | M3.1 |
| CAP-SYN-01 | Synthetic document and question generation | NOT_IMPLEMENTED | FR-SYN-002, FR-SYN-003, FR-SYN-004 | M5 |
| CAP-SYN-02 | Question taxonomy, adversarial cases and reference annotations | NOT_IMPLEMENTED | FR-SYN-005, FR-SYN-006, FR-SYN-007 | M5 |
| CAP-SYN-03 | Dataset validation, annotation, versioning, golden/holdout, contamination control | NOT_IMPLEMENTED | FR-SYN-008, FR-SYN-009, FR-SYN-010, FR-SYN-011, FR-SYN-012, FR-SYN-013, FR-SYN-014 | M4.1 |
| CAP-EVAL-01 | Retrieval and context metrics | NOT_IMPLEMENTED | FR-REVAL-001, FR-REVAL-002, FR-REVAL-003, FR-REVAL-004, FR-REVAL-005, FR-OBS-003, FR-OBS-004 | M4.1 |
| CAP-EVAL-02 | Evaluation runner and reproducibility | NOT_IMPLEMENTED | FR-REVAL-006, FR-REVAL-007, FR-EXP-016 | M3.1 |
| CAP-EVAL-03 | Generation evaluation and judge calibration | NOT_IMPLEMENTED | FR-GEVAL-001, FR-GEVAL-002, FR-GEVAL-003, FR-GEVAL-004, FR-GEVAL-005, FR-GEVAL-006, FR-GEVAL-007, FR-GEVAL-008 | M3.1 |
| CAP-EVAL-04 | Graph evaluation | NOT_IMPLEMENTED | FR-GREVAL-001, FR-GREVAL-002, FR-GREVAL-003, FR-GREVAL-004, FR-GREVAL-005 | M10.2 |
| CAP-OBS-01 | Metrics, health and alerts | NOT_IMPLEMENTED | FR-OBS-001, FR-OBS-002, FR-OBS-005, FR-OBS-006, FR-OBS-007, FR-OBS-008, FR-OBS-009, FR-OBS-010, FR-OBS-014, FR-CE-015 | M3.1 |
| CAP-OBS-02 | Tracing, structured logging and execution traces | NOT_IMPLEMENTED | FR-CHAT-009, FR-OBS-011, FR-OBS-012, FR-OBS-013 | M1.4 |
| CAP-EXP-01 | Experiment management and comparisons | NOT_IMPLEMENTED | FR-CHK-011, FR-EMB-011, FR-CHAT-010, FR-EXP-001, FR-EXP-002, FR-EXP-003, FR-EXP-005, FR-EXP-006, FR-EXP-007, FR-EXP-008, FR-EXP-009, FR-EXP-010, FR-EXP-011, FR-EXP-012, FR-EXP-013, FR-EXP-015 | M4 |
| CAP-EXP-02 | Online A/B testing | NOT_IMPLEMENTED | FR-EXP-004 | M17 |
| CAP-EXP-03 | Failure analysis | NOT_IMPLEMENTED | FR-EXP-014, FR-CE-010 | M4.2 |
| CAP-CE-01 | Baselines, triggers and metric history | NOT_IMPLEMENTED | FR-CE-001, FR-CE-002, FR-CE-003, FR-CE-014 | M4.1 |
| CAP-CE-02 | Regression gates (quality, security, cost, latency) | NOT_IMPLEMENTED | FR-CE-004, FR-CE-005, FR-CE-006, FR-CE-007, FR-CE-008, FR-CE-009, FR-CE-018 | M4.1 |
| CAP-CE-03 | Promotion, canary and rollback | NOT_IMPLEMENTED | FR-CE-011, FR-CE-012, FR-CE-013 | M16 |
| CAP-CE-04 | Feedback and continuous improvement | NOT_IMPLEMENTED | FR-CE-016, FR-CE-017 | M17 |
| CAP-SEC-01 | Identity, roles and KB/document authorization | NOT_IMPLEMENTED | FR-KB-019, FR-RET-021, FR-ADM-001, FR-ADM-002 | M3.2 |
| CAP-SEC-02 | Ingestion safety controls | NOT_IMPLEMENTED | FR-KB-021 | M1.4 |
| CAP-SEC-03 | Audit logging | NOT_IMPLEMENTED | FR-ADM-004 | M18 |
