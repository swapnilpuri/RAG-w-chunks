# Requirements Traceability Matrix

> **Status:** M0 deliverable — PROPOSED, pending human review. Generated from the M0 register data; edit the JSON/CSV source registers and regenerate rather than editing tables by hand.
> **Baseline:** branch `cleanup/blog-prep` @ `cc3a174` + uncommitted working tree (see BUILD_AND_TEST_BASELINE.md).

Chain: **Requirement → Capability → Finding → Milestone → Acceptance criterion → Verification evidence**. Evidence paths are relative to `docs/milestones/M0/evidence/` for M0 entries.

Machine-readable: [traceability_matrix.csv](traceability_matrix.csv).

| Requirement | Title | Capability | Capability status | Findings | Milestone | Acceptance | Verification evidence |
|---|---|---|---|---|---|---|---|
| FR-KB-001 | Multiple knowledge bases | CAP-KB-01 | NOT_IMPLEMENTED | ARCH-005 | M6.1 | AC-FR-KB-001 | Pending — M6.1 |
| FR-KB-002 | Collections within a knowledge base | CAP-KB-01 | NOT_IMPLEMENTED | — | M6.1 | AC-FR-KB-002 | Pending — M6.1 |
| FR-KB-003 | Document upload API | CAP-KB-02 | NOT_IMPLEMENTED | SEC-005 | M6.1 | AC-FR-KB-003 | Pending — M6.1 |
| FR-KB-004 | Folder-based ingestion (preserve) | CAP-EX-001 | IMPLEMENTED_AND_VERIFIED | DEF-011, DEF-012 | M1.2 | AC-FR-KB-004 | M0: Harness: file → archive, rows created (m0-ingestion-harness.log). DocumentIngestionRoute.java:86-99 |
| FR-KB-005 | Core formats PDF, DOCX, XLSX, Markdown, TXT | CAP-EX-002 | IMPLEMENTED_NOT_VERIFIED | DEF-020 | M1.2 | AC-FR-KB-005 | Pending — M1.2 |
| FR-KB-006 | HTML ingestion | CAP-KB-03 | NOT_IMPLEMENTED | — | M6.3 | AC-FR-KB-006 | Pending — M6.3 |
| FR-KB-007 | OCR | CAP-KB-03 | NOT_IMPLEMENTED | DEF-009 | M6.3 | AC-FR-KB-007 | Pending — M6.3 |
| FR-KB-008 | Structured table extraction | CAP-KB-03 | NOT_IMPLEMENTED | — | M6.3 | AC-FR-KB-008 | Pending — M6.3 |
| FR-KB-009 | Metadata management | CAP-KB-01 | NOT_IMPLEMENTED | — | M6.1 | AC-FR-KB-009 | Pending — M6.1 |
| FR-KB-010 | Content hashing | CAP-KB-04 | NOT_IMPLEMENTED | DEF-010 | M1.2 | AC-FR-KB-010 | Pending — M1.2 |
| FR-KB-011 | Duplicate detection policy | CAP-KB-04 | NOT_IMPLEMENTED | DEF-010 | M1.2 | AC-FR-KB-011 | Pending — M1.2 |
| FR-KB-012 | Document versioning | CAP-KB-04 | NOT_IMPLEMENTED | DEF-010 | M6.1 | AC-FR-KB-012 | Pending — M6.1 |
| FR-KB-013 | Incremental ingestion | CAP-KB-04 | NOT_IMPLEMENTED | — | M6.1 | AC-FR-KB-013 | Pending — M6.1 |
| FR-KB-014 | Document deletion | CAP-KB-02 | NOT_IMPLEMENTED | — | M6.1 | AC-FR-KB-014 | Pending — M6.1 |
| FR-KB-015 | Reprocessing | CAP-KB-02 | NOT_IMPLEMENTED | — | M6.1 | AC-FR-KB-015 | Pending — M6.1 |
| FR-KB-016 | Failed ingestion recovery | CAP-KB-05 | NOT_IMPLEMENTED | DEF-012, DEF-008 | M1.2 | AC-FR-KB-016 | Pending — M1.2 |
| FR-KB-017 | Ingestion job tracking | CAP-KB-05 | NOT_IMPLEMENTED | — | M6.1 | AC-FR-KB-017 | Pending — M6.1 |
| FR-KB-018 | Document lineage | CAP-KB-04 | NOT_IMPLEMENTED | — | M6.1 | AC-FR-KB-018 | Pending — M6.1 |
| FR-KB-019 | Document-level access control | CAP-SEC-01 | NOT_IMPLEMENTED | SEC-001, ARCH-005 | M3.2 | AC-FR-KB-019 | Pending — M3.2 |
| FR-KB-020 | No-text and unsupported content handling | CAP-KB-05 | NOT_IMPLEMENTED | DEF-009 | M1.2 | AC-FR-KB-020 | Pending — M1.2 |
| FR-KB-021 | Ingestion safety limits | CAP-SEC-02 | NOT_IMPLEMENTED | SEC-005 | M1.4 | AC-FR-KB-021 | Pending — M1.4 |
| FR-CHK-001 | Fixed-size chunking | CAP-CHK-01 | NOT_IMPLEMENTED | — | M6.2 | AC-FR-CHK-001 | Pending — M6.2 |
| FR-CHK-002 | Sliding-window overlap correctness | CAP-EX-008 | PARTIALLY_IMPLEMENTED | DEF-005, DEF-006 | M1.2 | AC-FR-CHK-002 | M0: Overlap lost on 28/30 boundaries (probe); stored overlap 0 (harness). |
| FR-CHK-003 | Recursive chunking | CAP-CHK-01 | NOT_IMPLEMENTED | — | M6.2 | AC-FR-CHK-003 | Pending — M6.2 |
| FR-CHK-004 | Semantic chunking | CAP-CHK-01 | NOT_IMPLEMENTED | — | M6.2 | AC-FR-CHK-004 | Pending — M6.2 |
| FR-CHK-005 | Sentence and paragraph-aware chunking | CAP-CHK-01 | NOT_IMPLEMENTED | DEF-007 | M6.2 | AC-FR-CHK-005 | Pending — M6.2 |
| FR-CHK-006 | Structure-aware chunking | CAP-CHK-02 | NOT_IMPLEMENTED | — | M6.2 | AC-FR-CHK-006 | Pending — M6.2 |
| FR-CHK-007 | Parent-child chunking | CAP-CHK-02 | NOT_IMPLEMENTED | — | M6.2 | AC-FR-CHK-007 | Pending — M6.2 |
| FR-CHK-008 | Hierarchical chunking | CAP-CHK-02 | NOT_IMPLEMENTED | — | M6.2 | AC-FR-CHK-008 | Pending — M6.2 |
| FR-CHK-009 | Token-aware chunking | CAP-CHK-01 | NOT_IMPLEMENTED | DEF-007 | M6.2 | AC-FR-CHK-009 | Pending — M6.2 |
| FR-CHK-010 | Versioned chunking profiles | CAP-CHK-03 | NOT_IMPLEMENTED | DEF-021 | M6.2 | AC-FR-CHK-010 | Pending — M6.2 |
| FR-CHK-011 | Chunking strategy comparison | CAP-EXP-01 | NOT_IMPLEMENTED | — | M6.2 | AC-FR-CHK-011 | Pending — M6.2 |
| FR-CHK-012 | Chunk provenance and visualization | CAP-CHK-03 | NOT_IMPLEMENTED | — | M6.2 | AC-FR-CHK-012 | Pending — M6.2 |
| FR-CHK-013 | Unicode-safe boundaries | CAP-EX-007 | IMPLEMENTED_AND_VERIFIED | DEF-007 | M1.2 | AC-FR-CHK-013 | M0: Probe + existing tests. StreamingChunkingService.java:87-120 |
| FR-CHK-014 | Source span offsets for evaluation | CAP-CHK-03 | NOT_IMPLEMENTED | — | M3.1 | AC-FR-CHK-014 | Pending — M3.1 |
| FR-EMB-001 | Multiple embedding providers | CAP-EMB-01 | NOT_IMPLEMENTED | ARCH-003 | M7 | AC-FR-EMB-001 | Pending — M7 |
| FR-EMB-002 | Local and cloud embedding models | CAP-EMB-01 | NOT_IMPLEMENTED | — | M7 | AC-FR-EMB-002 | Pending — M7 |
| FR-EMB-003 | Configurable dimensions | CAP-EMB-02 | NOT_IMPLEMENTED | DEF-004 | M7 | AC-FR-EMB-003 | Pending — M7 |
| FR-EMB-004 | Versioned embedding profiles | CAP-EMB-02 | NOT_IMPLEMENTED | DEF-004, DEF-017 | M3.1 | AC-FR-EMB-004 | Pending — M3.1 |
| FR-EMB-005 | Batch embeddings | CAP-EMB-01 | NOT_IMPLEMENTED | PERF-001 | M7 | AC-FR-EMB-005 | Pending — M7 |
| FR-EMB-006 | Embedding normalization | CAP-EMB-02 | NOT_IMPLEMENTED | DEF-017 | M1.3 | AC-FR-EMB-006 | Pending — M1.3 |
| FR-EMB-007 | Embedding cache | CAP-EMB-01 | NOT_IMPLEMENTED | — | M7 | AC-FR-EMB-007 | Pending — M7 |
| FR-EMB-008 | Re-embedding workflow | CAP-EMB-03 | NOT_IMPLEMENTED | — | M7 | AC-FR-EMB-008 | Pending — M7 |
| FR-EMB-009 | Exact and approximate search | CAP-EMB-03 | NOT_IMPLEMENTED | DEF-002 | M7 | AC-FR-EMB-009 | Pending — M7 |
| FR-EMB-010 | Vector index optimization | CAP-EMB-03 | NOT_IMPLEMENTED | DEF-002 | M1.1 | AC-FR-EMB-010 | Pending — M1.1 |
| FR-EMB-011 | Embedding model comparison | CAP-EXP-01 | NOT_IMPLEMENTED | — | M7 | AC-FR-EMB-011 | Pending — M7 |
| FR-EMB-012 | Optional embedding fine-tuning | CAP-MDL-03 | NOT_IMPLEMENTED | — | M15 | AC-FR-EMB-012 | Pending — M15 |
| FR-EMB-013 | Embedding visualization | CAP-EMB-04 | NOT_IMPLEMENTED | — | M7 | AC-FR-EMB-013 | Pending — M7 |
| FR-EMB-014 | Task-type-aware embeddings | CAP-EMB-02 | NOT_IMPLEMENTED | ARCH-003 | M7 | AC-FR-EMB-014 | Pending — M7 |
| FR-RET-001 | Preserve Basic Vector RAG | CAP-EX-018 | IMPLEMENTED_AND_VERIFIED | DEF-013, DEF-016 | M1.3 | AC-FR-RET-001 | M0: Harness against disposable DB with synthetic vectors and mocked models. |
| FR-RET-002 | Preserve Enhanced Vector RAG | CAP-EX-019 | IMPLEMENTED_AND_VERIFIED | DEF-015, PERF-002 | M1.3 | AC-FR-RET-002 | M0: Harness; evidence displacement observed. |
| FR-RET-003 | Dense retrieval | CAP-RET-01 | NOT_IMPLEMENTED | — | M3.1 | AC-FR-RET-003 | Pending — M3.1 |
| FR-RET-004 | Sparse retrieval | CAP-RET-02 | NOT_IMPLEMENTED | — | M8 | AC-FR-RET-004 | Pending — M8 |
| FR-RET-005 | BM25 | CAP-RET-02 | NOT_IMPLEMENTED | — | M8 | AC-FR-RET-005 | Pending — M8 |
| FR-RET-006 | Hybrid search | CAP-RET-02 | NOT_IMPLEMENTED | — | M8 | AC-FR-RET-006 | Pending — M8 |
| FR-RET-007 | Hierarchical RAG | CAP-RET-03 | NOT_IMPLEMENTED | — | M9 | AC-FR-RET-007 | Pending — M9 |
| FR-RET-008 | Parent-child retrieval | CAP-RET-03 | NOT_IMPLEMENTED | — | M9 | AC-FR-RET-008 | Pending — M9 |
| FR-RET-009 | Metadata filtering | CAP-RET-01 | NOT_IMPLEMENTED | — | M8 | AC-FR-RET-009 | Pending — M8 |
| FR-RET-010 | Graph RAG local search | CAP-KG-02 | NOT_IMPLEMENTED | — | M11 | AC-FR-RET-010 | Pending — M11 |
| FR-RET-011 | Graph RAG global search | CAP-KG-02 | NOT_IMPLEMENTED | — | M11 | AC-FR-RET-011 | Pending — M11 |
| FR-RET-012 | Multi-hop graph retrieval | CAP-KG-02 | NOT_IMPLEMENTED | — | M11 | AC-FR-RET-012 | Pending — M11 |
| FR-RET-013 | Vector-guided graph traversal | CAP-KG-03 | NOT_IMPLEMENTED | — | M12 | AC-FR-RET-013 | Pending — M12 |
| FR-RET-014 | Hybrid graph-vector search | CAP-KG-03 | NOT_IMPLEMENTED | — | M12 | AC-FR-RET-014 | Pending — M12 |
| FR-RET-015 | Adaptive RAG | CAP-RET-04 | NOT_IMPLEMENTED | — | M13 | AC-FR-RET-015 | Pending — M13 |
| FR-RET-016 | Corrective RAG | CAP-RET-04 | NOT_IMPLEMENTED | — | M13 | AC-FR-RET-016 | Pending — M13 |
| FR-RET-017 | Self-reflective RAG | CAP-RET-05 | NOT_IMPLEMENTED | — | M14 | AC-FR-RET-017 | Pending — M14 |
| FR-RET-018 | Agentic RAG | CAP-RET-05 | NOT_IMPLEMENTED | — | M14 | AC-FR-RET-018 | Pending — M14 |
| FR-RET-019 | Multimodal extension point | CAP-RET-06 | NOT_IMPLEMENTED | — | post-M19 | AC-FR-RET-019 | Pending — post-M19 |
| FR-RET-020 | Strategy registry | CAP-RET-01 | NOT_IMPLEMENTED | — | M3.1 | AC-FR-RET-020 | Pending — M3.1 |
| FR-RET-021 | Scoped and authorized retrieval | CAP-SEC-01 | NOT_IMPLEMENTED | SEC-001 | M3.2 | AC-FR-RET-021 | Pending — M3.2 |
| FR-QRY-001 | Query rewriting | CAP-QRY-01 | NOT_IMPLEMENTED | — | M9 | AC-FR-QRY-001 | Pending — M9 |
| FR-QRY-002 | Query expansion | CAP-QRY-01 | NOT_IMPLEMENTED | — | M9 | AC-FR-QRY-002 | Pending — M9 |
| FR-QRY-003 | Query decomposition | CAP-QRY-01 | NOT_IMPLEMENTED | — | M9 | AC-FR-QRY-003 | Pending — M9 |
| FR-QRY-004 | Multi-query generation | CAP-QRY-01 | NOT_IMPLEMENTED | — | M9 | AC-FR-QRY-004 | Pending — M9 |
| FR-QRY-005 | HyDE | CAP-QRY-01 | NOT_IMPLEMENTED | — | M9 | AC-FR-QRY-005 | Pending — M9 |
| FR-QRY-006 | Step-back prompting | CAP-QRY-01 | NOT_IMPLEMENTED | — | M9 | AC-FR-QRY-006 | Pending — M9 |
| FR-QRY-007 | Conversational contextualization | CAP-QRY-01 | NOT_IMPLEMENTED | DEF-022 | M9 | AC-FR-QRY-007 | Pending — M9 |
| FR-QRY-008 | Query intent classification | CAP-RET-04 | NOT_IMPLEMENTED | — | M13 | AC-FR-QRY-008 | Pending — M13 |
| FR-QRY-009 | Reciprocal Rank Fusion | CAP-RET-02 | NOT_IMPLEMENTED | — | M8 | AC-FR-QRY-009 | Pending — M8 |
| FR-QRY-010 | Weighted score fusion | CAP-RET-02 | NOT_IMPLEMENTED | — | M8 | AC-FR-QRY-010 | Pending — M8 |
| FR-QRY-011 | Cross-encoder reranking | CAP-QRY-02 | NOT_IMPLEMENTED | — | M9 | AC-FR-QRY-011 | Pending — M9 |
| FR-QRY-012 | Maximal Marginal Relevance | CAP-QRY-02 | NOT_IMPLEMENTED | — | M9 | AC-FR-QRY-012 | Pending — M9 |
| FR-QRY-013 | Context compression | CAP-QRY-02 | NOT_IMPLEMENTED | — | M9 | AC-FR-QRY-013 | Pending — M9 |
| FR-QRY-014 | Context deduplication (preserve) | CAP-EX-020 | IMPLEMENTED_NOT_VERIFIED | DEF-006 | M1.3 | AC-FR-QRY-014 | Pending — M1.3 |
| FR-QRY-015 | Dynamic top-K | CAP-QRY-02 | NOT_IMPLEMENTED | — | M13 | AC-FR-QRY-015 | Pending — M13 |
| FR-QRY-016 | Token budgeting | CAP-EX-021 | PARTIALLY_IMPLEMENTED | DEF-015, DEF-016 | M1.3 | AC-FR-QRY-016 | M0: Harness: enforced but displaces top evidence; Basic has none. |
| FR-KG-001 | Knowledge graph construction pipeline | CAP-KG-01 | NOT_IMPLEMENTED | — | M10.1 | AC-FR-KG-001 | Pending — M10.1 |
| FR-KG-002 | Entity extraction | CAP-KG-01 | NOT_IMPLEMENTED | — | M10.1 | AC-FR-KG-002 | Pending — M10.1 |
| FR-KG-003 | Relationship extraction | CAP-KG-01 | NOT_IMPLEMENTED | — | M10.1 | AC-FR-KG-003 | Pending — M10.1 |
| FR-KG-004 | Entity resolution | CAP-KG-01 | NOT_IMPLEMENTED | — | M10.2 | AC-FR-KG-004 | Pending — M10.2 |
| FR-KG-005 | Ontology management | CAP-KG-04 | NOT_IMPLEMENTED | — | M10.2 | AC-FR-KG-005 | Pending — M10.2 |
| FR-KG-006 | Relationship validation | CAP-KG-04 | NOT_IMPLEMENTED | — | M10.2 | AC-FR-KG-006 | Pending — M10.2 |
| FR-KG-007 | Source provenance | CAP-KG-01 | NOT_IMPLEMENTED | — | M10.1 | AC-FR-KG-007 | Pending — M10.1 |
| FR-KG-008 | Graph versioning | CAP-KG-04 | NOT_IMPLEMENTED | — | M10.2 | AC-FR-KG-008 | Pending — M10.2 |
| FR-KG-009 | Incremental graph updates | CAP-KG-04 | NOT_IMPLEMENTED | — | M10.2 | AC-FR-KG-009 | Pending — M10.2 |
| FR-KG-010 | Community detection | CAP-KG-02 | NOT_IMPLEMENTED | — | M11 | AC-FR-KG-010 | Pending — M11 |
| FR-KG-011 | Community summarization | CAP-KG-02 | NOT_IMPLEMENTED | — | M11 | AC-FR-KG-011 | Pending — M11 |
| FR-KG-012 | Hybrid lexical-vector-graph retrieval | CAP-KG-03 | NOT_IMPLEMENTED | — | M12 | AC-FR-KG-012 | Pending — M12 |
| FR-KG-013 | Safe text-to-Cypher | CAP-KG-02 | NOT_IMPLEMENTED | SEC-008 | M11 | AC-FR-KG-013 | Pending — M11 |
| FR-KG-014 | Interactive graph visualization | CAP-KG-05 | NOT_IMPLEMENTED | — | M10.1 | AC-FR-KG-014 | Pending — M10.1 |
| FR-KG-015 | Graph impact analysis | CAP-KG-05 | NOT_IMPLEMENTED | — | M12 | AC-FR-KG-015 | Pending — M12 |
| FR-KG-016 | Graph consistency checks | CAP-KG-04 | NOT_IMPLEMENTED | — | M10.2 | AC-FR-KG-016 | Pending — M10.2 |
| FR-MDL-001 | Provider-independent model integration | CAP-MDL-01 | NOT_IMPLEMENTED | ARCH-003 | M7 | AC-FR-MDL-001 | Pending — M7 |
| FR-MDL-002 | Google Gemini adapter (preserve) | CAP-MDL-01 | NOT_IMPLEMENTED | — | M1.3 | AC-FR-MDL-002 | Pending — M1.3 |
| FR-MDL-003 | OpenAI adapter | CAP-MDL-01 | NOT_IMPLEMENTED | — | M7 | AC-FR-MDL-003 | Pending — M7 |
| FR-MDL-004 | Azure OpenAI adapter | CAP-MDL-01 | NOT_IMPLEMENTED | — | M7 | AC-FR-MDL-004 | Pending — M7 |
| FR-MDL-005 | Ollama adapter | CAP-MDL-01 | NOT_IMPLEMENTED | — | M7 | AC-FR-MDL-005 | Pending — M7 |
| FR-MDL-006 | Extensible adapters | CAP-MDL-01 | NOT_IMPLEMENTED | — | M7 | AC-FR-MDL-006 | Pending — M7 |
| FR-MDL-007 | Independent model roles | CAP-MDL-01 | NOT_IMPLEMENTED | — | M7 | AC-FR-MDL-007 | Pending — M7 |
| FR-MDL-008 | Model registry | CAP-MDL-02 | NOT_IMPLEMENTED | — | M3.1 | AC-FR-MDL-008 | Pending — M3.1 |
| FR-MDL-009 | Prompt registry | CAP-MDL-02 | NOT_IMPLEMENTED | DEF-018 | M3.1 | AC-FR-MDL-009 | Pending — M3.1 |
| FR-MDL-010 | Model configuration versioning | CAP-MDL-02 | NOT_IMPLEMENTED | — | M3.1 | AC-FR-MDL-010 | Pending — M3.1 |
| FR-MDL-011 | Prompt versioning | CAP-MDL-02 | NOT_IMPLEMENTED | — | M3.1 | AC-FR-MDL-011 | Pending — M3.1 |
| FR-MDL-012 | Local-only execution profile | CAP-MDL-04 | NOT_IMPLEMENTED | SEC-006 | M7 | AC-FR-MDL-012 | Pending — M7 |
| FR-MDL-013 | Explicit cloud-usage authorization | CAP-MDL-04 | NOT_IMPLEMENTED | SEC-006, TEST-003 | M1.4 | AC-FR-MDL-013 | Pending — M1.4 |
| FR-MDL-014 | Cost and token budgets | CAP-MDL-04 | NOT_IMPLEMENTED | SEC-001 | M3.1 | AC-FR-MDL-014 | Pending — M3.1 |
| FR-MDL-015 | Model lifecycle and optional fine-tuning | CAP-MDL-03 | NOT_IMPLEMENTED | — | M15 | AC-FR-MDL-015 | Pending — M15 |
| FR-MDL-016 | Candidate promotion and rollback | CAP-MDL-03 | NOT_IMPLEMENTED | — | M15 | AC-FR-MDL-016 | Pending — M15 |
| FR-CHAT-001 | Chat with selectable pipeline | CAP-CHAT-01 | NOT_IMPLEMENTED | DEF-022 | M3.1 | AC-FR-CHAT-001 | Pending — M3.1 |
| FR-CHAT-002 | Structured citations | CAP-CHAT-02 | NOT_IMPLEMENTED | DEF-019 | M3.1 | AC-FR-CHAT-002 | Pending — M3.1 |
| FR-CHAT-003 | Evidence inspection | CAP-CHAT-02 | NOT_IMPLEMENTED | — | M3.1 | AC-FR-CHAT-003 | Pending — M3.1 |
| FR-CHAT-004 | Retrieval score visualization | CAP-CHAT-02 | NOT_IMPLEMENTED | — | M9 | AC-FR-CHAT-004 | Pending — M9 |
| FR-CHAT-005 | Streaming responses | CAP-CHAT-01 | NOT_IMPLEMENTED | PERF-004 | M3.1 | AC-FR-CHAT-005 | Pending — M3.1 |
| FR-CHAT-006 | Conversation-aware retrieval | CAP-CHAT-01 | NOT_IMPLEMENTED | — | M9 | AC-FR-CHAT-006 | Pending — M9 |
| FR-CHAT-007 | Visual pipeline designer | CAP-CHAT-03 | NOT_IMPLEMENTED | — | M13 | AC-FR-CHAT-007 | Pending — M13 |
| FR-CHAT-008 | Versioned pipeline configurations | CAP-CHAT-03 | NOT_IMPLEMENTED | — | M3.1 | AC-FR-CHAT-008 | Pending — M3.1 |
| FR-CHAT-009 | Pipeline execution history | CAP-OBS-02 | NOT_IMPLEMENTED | — | M3.1 | AC-FR-CHAT-009 | Pending — M3.1 |
| FR-CHAT-010 | Side-by-side pipeline comparison | CAP-EXP-01 | NOT_IMPLEMENTED | — | M4 | AC-FR-CHAT-010 | Pending — M4 |
| FR-CHAT-011 | Bounded adaptive/agentic execution | CAP-RET-04 | NOT_IMPLEMENTED | — | M13 | AC-FR-CHAT-011 | Pending — M13 |
| FR-CHAT-012 | Answer grounding | CAP-EX-022 | IMPLEMENTED_AND_VERIFIED | SEC-008 | M3.1 | AC-FR-CHAT-012 | M0: Rendered prompt captured (stray '$'); grounding effectiveness BLOCKED (needs live model). |
| FR-CHAT-013 | Answer verification | CAP-RET-05 | NOT_IMPLEMENTED | — | M14 | AC-FR-CHAT-013 | Pending — M14 |
| FR-CHAT-014 | Deterministic abstention | CAP-EX-024 | PARTIALLY_IMPLEMENTED | DEF-013, DEF-014 | M1.3 | AC-FR-CHAT-014 | M0: Harness: abstention via extra LLM call; conflated with errors. |
| FR-CHAT-015 | Technical failure transparency | CAP-EX-027 | PARTIALLY_IMPLEMENTED | DEF-013, SEC-009 | M1.3 | AC-FR-CHAT-015 | M0: 500 with raw message for generation failure; 200 for retrieval failures. |
| FR-CHAT-016 | Preserve existing Angular chat | CAP-EX-029 | IMPLEMENTED_NOT_VERIFIED | TEST-001 | M1.4 | AC-FR-CHAT-016 | Pending — M1.4 |
| FR-SYN-001 | Extend existing synthetic-data assets | CAP-EX-033 | IMPLEMENTED_AND_VERIFIED | DEF-020, TEST-005 | M1.2 | AC-FR-SYN-001 | M0: Parsed (utf-8-sig); all expected_sources resolve to corpus files. |
| FR-SYN-002 | Synthetic document generation | CAP-SYN-01 | NOT_IMPLEMENTED | — | M5 | AC-FR-SYN-002 | Pending — M5 |
| FR-SYN-003 | Query generation from source documents | CAP-SYN-01 | NOT_IMPLEMENTED | — | M5 | AC-FR-SYN-003 | Pending — M5 |
| FR-SYN-004 | Graph-based question generation | CAP-SYN-01 | NOT_IMPLEMENTED | — | M11 | AC-FR-SYN-004 | Pending — M11 |
| FR-SYN-005 | Question taxonomy coverage | CAP-SYN-02 | NOT_IMPLEMENTED | — | M5 | AC-FR-SYN-005 | Pending — M5 |
| FR-SYN-006 | Adversarial and prompt-injection cases | CAP-SYN-02 | NOT_IMPLEMENTED | SEC-008 | M5 | AC-FR-SYN-006 | Pending — M5 |
| FR-SYN-007 | Reference annotations | CAP-SYN-02 | NOT_IMPLEMENTED | — | M5 | AC-FR-SYN-007 | Pending — M5 |
| FR-SYN-008 | Dataset validation | CAP-SYN-03 | NOT_IMPLEMENTED | — | M5 | AC-FR-SYN-008 | Pending — M5 |
| FR-SYN-009 | Human annotation | CAP-SYN-03 | NOT_IMPLEMENTED | — | M5 | AC-FR-SYN-009 | Pending — M5 |
| FR-SYN-010 | Dataset versioning | CAP-SYN-03 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-SYN-010 | Pending — M4.1 |
| FR-SYN-011 | Golden datasets | CAP-SYN-03 | NOT_IMPLEMENTED | — | M5 | AC-FR-SYN-011 | Pending — M5 |
| FR-SYN-012 | Protected holdout datasets | CAP-SYN-03 | NOT_IMPLEMENTED | — | M5 | AC-FR-SYN-012 | Pending — M5 |
| FR-SYN-013 | Dataset import/export | CAP-SYN-03 | NOT_IMPLEMENTED | — | M5 | AC-FR-SYN-013 | Pending — M5 |
| FR-SYN-014 | Benchmark contamination prevention | CAP-SYN-03 | NOT_IMPLEMENTED | — | M5 | AC-FR-SYN-014 | Pending — M5 |
| FR-REVAL-001 | Deterministic retrieval metric suite | CAP-EVAL-01 | NOT_IMPLEMENTED | TEST-005 | M4.1 | AC-FR-REVAL-001 | Pending — M4.1 |
| FR-REVAL-002 | Context relevance, coverage, precision, recall | CAP-EVAL-01 | NOT_IMPLEMENTED | — | M4.2 | AC-FR-REVAL-002 | Pending — M4.2 |
| FR-REVAL-003 | Evaluation granularity | CAP-EVAL-01 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-REVAL-003 | Pending — M4.1 |
| FR-REVAL-004 | Chunking-invariant span relevance | CAP-EVAL-01 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-REVAL-004 | Pending — M4.1 |
| FR-REVAL-005 | ANN recall vs exact | CAP-EVAL-01 | NOT_IMPLEMENTED | DEF-002 | M7 | AC-FR-REVAL-005 | Pending — M7 |
| FR-REVAL-006 | Reproducible evaluation runs | CAP-EVAL-02 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-REVAL-006 | Pending — M4.1 |
| FR-REVAL-007 | Baseline retrieval runner | CAP-EVAL-02 | NOT_IMPLEMENTED | TEST-005 | M3.1 | AC-FR-REVAL-007 | Pending — M3.1 |
| FR-GEVAL-001 | Faithfulness and unsupported claims | CAP-EVAL-03 | NOT_IMPLEMENTED | — | M4.2 | AC-FR-GEVAL-001 | Pending — M4.2 |
| FR-GEVAL-002 | Answer correctness, relevance, completeness | CAP-EVAL-03 | NOT_IMPLEMENTED | — | M4.2 | AC-FR-GEVAL-002 | Pending — M4.2 |
| FR-GEVAL-003 | Citation precision and completeness | CAP-EVAL-03 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-GEVAL-003 | Pending — M4.1 |
| FR-GEVAL-004 | Abstention accuracy | CAP-EVAL-03 | NOT_IMPLEMENTED | DEF-013 | M3.1 | AC-FR-GEVAL-004 | Pending — M3.1 |
| FR-GEVAL-005 | Noise sensitivity | CAP-EVAL-03 | NOT_IMPLEMENTED | — | M4.2 | AC-FR-GEVAL-005 | Pending — M4.2 |
| FR-GEVAL-006 | Human evaluation | CAP-EVAL-03 | NOT_IMPLEMENTED | — | M5 | AC-FR-GEVAL-006 | Pending — M5 |
| FR-GEVAL-007 | LLM-as-judge calibration and versioning | CAP-EVAL-03 | NOT_IMPLEMENTED | — | M4.2 | AC-FR-GEVAL-007 | Pending — M4.2 |
| FR-GEVAL-008 | Incorrect vs insufficient evidence | CAP-EVAL-03 | NOT_IMPLEMENTED | — | M4.2 | AC-FR-GEVAL-008 | Pending — M4.2 |
| FR-GREVAL-001 | Graph extraction quality | CAP-EVAL-04 | NOT_IMPLEMENTED | — | M11 | AC-FR-GREVAL-001 | Pending — M11 |
| FR-GREVAL-002 | Graph retrieval quality | CAP-EVAL-04 | NOT_IMPLEMENTED | — | M11 | AC-FR-GREVAL-002 | Pending — M11 |
| FR-GREVAL-003 | Graph answer quality | CAP-EVAL-04 | NOT_IMPLEMENTED | — | M11 | AC-FR-GREVAL-003 | Pending — M11 |
| FR-GREVAL-004 | Graph consistency metrics | CAP-EVAL-04 | NOT_IMPLEMENTED | — | M10.2 | AC-FR-GREVAL-004 | Pending — M10.2 |
| FR-GREVAL-005 | Independently validated graph gold | CAP-EVAL-04 | NOT_IMPLEMENTED | — | M11 | AC-FR-GREVAL-005 | Pending — M11 |
| FR-OBS-001 | Latency metrics | CAP-OBS-01 | NOT_IMPLEMENTED | ARCH-004 | M3.1 | AC-FR-OBS-001 | Pending — M3.1 |
| FR-OBS-002 | Throughput | CAP-OBS-01 | NOT_IMPLEMENTED | — | M3.1 | AC-FR-OBS-002 | Pending — M3.1 |
| FR-OBS-003 | Retrieval diversity and redundancy | CAP-EVAL-01 | NOT_IMPLEMENTED | — | M4.2 | AC-FR-OBS-003 | Pending — M4.2 |
| FR-OBS-004 | Stability and paraphrase robustness | CAP-EVAL-01 | NOT_IMPLEMENTED | — | M4.2 | AC-FR-OBS-004 | Pending — M4.2 |
| FR-OBS-005 | Error rates by class | CAP-OBS-01 | NOT_IMPLEMENTED | DEF-013 | M3.1 | AC-FR-OBS-005 | Pending — M3.1 |
| FR-OBS-006 | Cache hit rates | CAP-OBS-01 | NOT_IMPLEMENTED | — | M7 | AC-FR-OBS-006 | Pending — M7 |
| FR-OBS-007 | Token consumption and cost per query | CAP-OBS-01 | NOT_IMPLEMENTED | — | M3.1 | AC-FR-OBS-007 | Pending — M3.1 |
| FR-OBS-008 | Index and graph freshness | CAP-OBS-01 | NOT_IMPLEMENTED | — | M7 | AC-FR-OBS-008 | Pending — M7 |
| FR-OBS-009 | Ingestion throughput | CAP-OBS-01 | NOT_IMPLEMENTED | PERF-001 | M3.1 | AC-FR-OBS-009 | Pending — M3.1 |
| FR-OBS-010 | Resource utilization | CAP-OBS-01 | NOT_IMPLEMENTED | DEF-008 | M3.1 | AC-FR-OBS-010 | Pending — M3.1 |
| FR-OBS-011 | Distributed tracing | CAP-OBS-02 | NOT_IMPLEMENTED | — | M3.1 | AC-FR-OBS-011 | Pending — M3.1 |
| FR-OBS-012 | Structured logging with redaction | CAP-OBS-02 | NOT_IMPLEMENTED | SEC-003 | M1.4 | AC-FR-OBS-012 | Pending — M1.4 |
| FR-OBS-013 | Query execution traces | CAP-OBS-02 | NOT_IMPLEMENTED | — | M3.1 | AC-FR-OBS-013 | Pending — M3.1 |
| FR-OBS-014 | Health checks | CAP-OBS-01 | NOT_IMPLEMENTED | ARCH-004 | M3.1 | AC-FR-OBS-014 | Pending — M3.1 |
| FR-EXP-001 | Versioned experiment configurations | CAP-EXP-01 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-EXP-001 | Pending — M4.1 |
| FR-EXP-002 | Baseline vs candidate comparison | CAP-EXP-01 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-EXP-002 | Pending — M4.1 |
| FR-EXP-003 | Multiple strategy comparison | CAP-EXP-01 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-EXP-003 | Pending — M4.1 |
| FR-EXP-004 | Online A/B testing | CAP-EXP-02 | NOT_IMPLEMENTED | — | M17 | AC-FR-EXP-004 | Pending — M17 |
| FR-EXP-005 | Ablation testing | CAP-EXP-01 | NOT_IMPLEMENTED | — | M9 | AC-FR-EXP-005 | Pending — M9 |
| FR-EXP-006 | Hyperparameter experiments | CAP-EXP-01 | NOT_IMPLEMENTED | — | M9 | AC-FR-EXP-006 | Pending — M9 |
| FR-EXP-007 | Chunking comparisons | CAP-EXP-01 | NOT_IMPLEMENTED | — | M6.2 | AC-FR-EXP-007 | Pending — M6.2 |
| FR-EXP-008 | Embedding model comparisons | CAP-EXP-01 | NOT_IMPLEMENTED | — | M7 | AC-FR-EXP-008 | Pending — M7 |
| FR-EXP-009 | Reranker comparisons | CAP-EXP-01 | NOT_IMPLEMENTED | — | M9 | AC-FR-EXP-009 | Pending — M9 |
| FR-EXP-010 | Quality/latency/cost trade-off analysis | CAP-EXP-01 | NOT_IMPLEMENTED | — | M4.2 | AC-FR-EXP-010 | Pending — M4.2 |
| FR-EXP-011 | Statistical confidence intervals | CAP-EXP-01 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-EXP-011 | Pending — M4.1 |
| FR-EXP-012 | Repeated stochastic evaluations | CAP-EXP-01 | NOT_IMPLEMENTED | — | M4.2 | AC-FR-EXP-012 | Pending — M4.2 |
| FR-EXP-013 | Experiment history | CAP-EXP-01 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-EXP-013 | Pending — M4.1 |
| FR-EXP-014 | Failure analysis | CAP-EXP-03 | NOT_IMPLEMENTED | — | M4.2 | AC-FR-EXP-014 | Pending — M4.2 |
| FR-EXP-015 | Benchmark report export | CAP-EXP-01 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-EXP-015 | Pending — M4.1 |
| FR-EXP-016 | Reproducible experiment snapshots | CAP-EVAL-02 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-EXP-016 | Pending — M4.1 |
| FR-CE-001 | Evaluation triggers | CAP-CE-01 | NOT_IMPLEMENTED | — | M16 | AC-FR-CE-001 | Pending — M16 |
| FR-CE-002 | Approved baselines | CAP-CE-01 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-CE-002 | Pending — M4.1 |
| FR-CE-003 | Candidate evaluation | CAP-CE-01 | NOT_IMPLEMENTED | — | M16 | AC-FR-CE-003 | Pending — M16 |
| FR-CE-004 | Absolute metric thresholds | CAP-CE-02 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-CE-004 | Pending — M4.1 |
| FR-CE-005 | Relative regression thresholds | CAP-CE-02 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-CE-005 | Pending — M4.1 |
| FR-CE-006 | Category-specific gates | CAP-CE-02 | NOT_IMPLEMENTED | — | M16 | AC-FR-CE-006 | Pending — M16 |
| FR-CE-007 | Security regression gates | CAP-CE-02 | NOT_IMPLEMENTED | SEC-008 | M4.2 | AC-FR-CE-007 | Pending — M4.2 |
| FR-CE-008 | Cost and latency budgets | CAP-CE-02 | NOT_IMPLEMENTED | — | M16 | AC-FR-CE-008 | Pending — M16 |
| FR-CE-009 | Significance and uncertainty reporting | CAP-CE-02 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-CE-009 | Pending — M4.1 |
| FR-CE-010 | Failed candidate investigation | CAP-EXP-03 | NOT_IMPLEMENTED | — | M16 | AC-FR-CE-010 | Pending — M16 |
| FR-CE-011 | Human-approved promotion | CAP-CE-03 | NOT_IMPLEMENTED | — | M16 | AC-FR-CE-011 | Pending — M16 |
| FR-CE-012 | Canary deployment | CAP-CE-03 | NOT_IMPLEMENTED | — | M19 | AC-FR-CE-012 | Pending — M19 |
| FR-CE-013 | Rollback | CAP-CE-03 | NOT_IMPLEMENTED | — | M16 | AC-FR-CE-013 | Pending — M16 |
| FR-CE-014 | Historical metric tracking | CAP-CE-01 | NOT_IMPLEMENTED | — | M17 | AC-FR-CE-014 | Pending — M17 |
| FR-CE-015 | Alerts | CAP-OBS-01 | NOT_IMPLEMENTED | — | M17 | AC-FR-CE-015 | Pending — M17 |
| FR-CE-016 | Human feedback | CAP-CE-04 | NOT_IMPLEMENTED | — | M17 | AC-FR-CE-016 | Pending — M17 |
| FR-CE-017 | Continuous improvement workflow | CAP-CE-04 | NOT_IMPLEMENTED | — | M17 | AC-FR-CE-017 | Pending — M17 |
| FR-CE-018 | No automatic escalation | CAP-CE-02 | NOT_IMPLEMENTED | — | M4.1 | AC-FR-CE-018 | Pending — M4.1 |
| FR-ADM-001 | Login and identity | CAP-SEC-01 | NOT_IMPLEMENTED | SEC-001 | M3.2 | AC-FR-ADM-001 | Pending — M3.2 |
| FR-ADM-002 | Roles and permissions administration | CAP-SEC-01 | NOT_IMPLEMENTED | — | M3.2 | AC-FR-ADM-002 | Pending — M3.2 |
| FR-ADM-003 | Provider and budget administration | CAP-MDL-04 | NOT_IMPLEMENTED | SEC-006 | M7 | AC-FR-ADM-003 | Pending — M7 |
| FR-ADM-004 | Audit log access | CAP-SEC-03 | NOT_IMPLEMENTED | — | M18 | AC-FR-ADM-004 | Pending — M18 |
| NFR-SEC-001 | All non-health API endpoints require authentication outside the `dev` profile. | — | — | SEC-001 | M1.4 (API key) / M3.2 (OIDC) | AC-NFR-SEC-001 | Pending — M1.4 (API key) / M3.2 (OIDC) |
| NFR-SEC-002 | No debug/diagnostic endpoint is reachable in non-dev profiles. | — | — | SEC-002 | M1.4 | AC-NFR-SEC-002 | Pending — M1.4 |
| NFR-SEC-003 | Runtime dependencies have no unremediated Critical/High advisories applicable to | — | — | SEC-004 | M1.4 | AC-NFR-SEC-003 | Pending — M1.4 |
| NFR-SEC-004 | Secrets are never committed, logged, returned by APIs or placed in URLs. | — | — | SEC-006 | M1.4 | AC-NFR-SEC-004 | Pending — M1.4 |
| NFR-SEC-005 | Prompt-injection attack success rate on the adversarial suite. | — | — | SEC-008 | M4.2 | AC-NFR-SEC-005 | Pending — M4.2 |
| NFR-SEC-006 | Text-to-Cypher and any generated query execution is read-only and resource-limit | — | — | — | M11 | AC-NFR-SEC-006 | Pending — M11 |
| NFR-PRV-001 | Default logs contain no raw queries, document text or personal data. | — | — | SEC-003 | M1.4 | AC-NFR-PRV-001 | Pending — M1.4 |
| NFR-PRV-002 | Stored metadata uses logical source URIs, not absolute host paths. | — | — | SEC-007 | M1.4 | AC-NFR-PRV-002 | Pending — M1.4 |
| NFR-PRV-003 | Trace payload capture is configurable with redaction and retention limits. | — | — | — | M3.1 | AC-NFR-PRV-003 | Pending — M3.1 |
| NFR-AUTHN-001 | Interactive users authenticate via OIDC; service accounts via client credentials | — | — | SEC-001 | M3.2 | AC-NFR-AUTHN-001 | Pending — M3.2 |
| NFR-AUTHZ-001 | Authorization decisions enforced server-side for every KB/document access includ | — | — | ARCH-005 | M3.2 | AC-NFR-AUTHZ-001 | Pending — M3.2 |
| NFR-DAC-001 | Document ACLs are applied before ranking (pre-filtering) so restricted content n | — | — | — | M3.2 | AC-NFR-DAC-001 | Pending — M3.2 |
| NFR-TEN-001 | Data model carries tenant/KB scope on every row to allow future multi-tenancy. | — | — | ARCH-005 | M3.2 | AC-NFR-TEN-001 | Pending — M3.2 |
| NFR-REL-001 | Classified error responses for every failure class; no technical failure returne | — | — | DEF-013 | M1.3 | AC-NFR-REL-001 | Pending — M1.3 |
| NFR-REL-002 | Provider calls use timeouts, retries with exponential backoff+jitter and circuit | — | — | PERF-004 | M1.3 | AC-NFR-REL-002 | Pending — M1.3 |
| NFR-REL-003 | Ingestion is idempotent: retrying a job never duplicates chunks. | — | — | DEF-012 | M1.2 | AC-NFR-REL-003 | Pending — M1.2 |
| NFR-AVL-001 | Query API availability in the target deployment. | — | — | — | M19 | AC-NFR-AVL-001 | Pending — M19 |
| NFR-PERF-001 | Retrieval latency (excluding generation) for top-10 on the reference corpus. | — | — | DEF-002, PERF-002 | M3.1 baseline / M7 | AC-NFR-PERF-001 | Pending — M3.1 baseline / M7 |
| NFR-PERF-002 | End-to-end answer latency with the default cloud model. | — | — | PERF-004 | M3.1 | AC-NFR-PERF-002 | Pending — M3.1 |
| NFR-PERF-003 | Ingestion throughput with batch embeddings. | — | — | PERF-001 | M7 | AC-NFR-PERF-003 | Pending — M7 |
| NFR-SCL-001 | Corpus scale supported by a single PostgreSQL node with ANN index. | — | — | DEF-002 | M7 | AC-NFR-SCL-001 | Pending — M7 |
| NFR-SCL-002 | Stateless API instances scale horizontally. | — | — | — | M18 | AC-NFR-SCL-002 | Pending — M18 |
| NFR-MNT-001 | Static analysis and formatting enforced in CI; no new High issues. | — | — | ARCH-002 | M2 | AC-NFR-MNT-001 | Pending — M2 |
| NFR-MNT-002 | Architecture decisions recorded as ADRs. | — | — | DOC-002 | M2 | AC-NFR-MNT-002 | Pending — M2 |
| NFR-EXT-001 | New retrieval strategy, provider adapter or metric added without modifying core  | — | — | ARCH-003 | M3.1 / M7 | AC-NFR-EXT-001 | Pending — M3.1 / M7 |
| NFR-TST-001 | Every pipeline stage runnable with deterministic fakes; CI makes zero paid provi | — | — | TEST-003, SEC-006 | M1.4 | AC-NFR-TST-001 | Pending — M1.4 |
| NFR-TST-002 | Line coverage for core modules. | — | — | TEST-002 | M2 | AC-NFR-TST-002 | Pending — M2 |
| NFR-ACC-001 | UI conforms to WCAG 2.2 AA. | — | — | DEF-022 | M1.4 (chat) / each UI milestone | AC-NFR-ACC-001 | Pending — M1.4 (chat) / each UI milestone |
| NFR-AUD-001 | Audit events for ingestion, deletion, permission, promotion and cloud-usage auth | — | — | — | M3.2 / M18 | AC-NFR-AUD-001 | Pending — M3.2 / M18 |
| NFR-OBS-001 | Every request has a correlation/trace id propagated to logs and traces. | — | — | ARCH-004 | M3.1 | AC-NFR-OBS-001 | Pending — M3.1 |
| NFR-OBS-002 | Golden-signal metrics (latency, traffic, errors, saturation) exported for API an | — | — | ARCH-004 | M3.1 | AC-NFR-OBS-002 | Pending — M3.1 |
| NFR-CON-001 | Chunks, embeddings, index and graph facts reference the same document version; n | — | — | DEF-010 | M6.1 | AC-NFR-CON-001 | Pending — M6.1 |
| NFR-CON-002 | Single schema migration history (Flyway) for all environments. | — | — | ARCH-001 | M1.1 | AC-NFR-CON-002 | Pending — M1.1 |
| NFR-RET-001 | Configurable retention for traces, logs, feedback and deleted document versions. | — | — | — | M18 | AC-NFR-RET-001 | Pending — M18 |
| NFR-BCK-001 | Database and object storage backups with tested restore. | — | — | — | M18 | AC-NFR-BCK-001 | Pending — M18 |
| NFR-DR-001 | Documented DR procedure for the production deployment. | — | — | — | M19 | AC-NFR-DR-001 | Pending — M19 |
| NFR-PORT-001 | Runs locally via Docker Compose and in Kubernetes via Helm with the same images. | — | — | ARCH-001 | M1.1 (compose) / M18 (Helm) | AC-NFR-PORT-001 | Pending — M1.1 (compose) / M18 (Helm) |
| NFR-RES-001 | Ingestion heap bounded independent of document size for text formats. | — | — | DEF-008, PERF-003 | M1.2 / M6.3 | AC-NFR-RES-001 | Pending — M1.2 / M6.3 |
| NFR-COST-001 | Per-request and per-period token/cost budgets enforced; cost per query reported. | — | — | SEC-001, DEF-014 | M3.1 | AC-NFR-COST-001 | Pending — M3.1 |
| NFR-PIND-001 | Switching providers for any role requires configuration only. | — | — | ARCH-003 | M7 | AC-NFR-PIND-001 | Pending — M7 |
| NFR-COMP-001 | Existing v1 endpoints and fields preserved; changes additive; breaking changes o | — | — | DEF-019 | M1.3 onward | AC-NFR-COMP-001 | Pending — M1.3 onward |
| NFR-REPRO-001 | Deterministic evaluation runs reproduce identical metrics from a snapshot; stoch | — | — | — | M4.1 | AC-NFR-REPRO-001 | Pending — M4.1 |
| NFR-REPRO-002 | Builds are reproducible across supported JDKs and pinned images. | — | — | DEF-003, ARCH-001 | M1.1 | AC-NFR-REPRO-002 | Pending — M1.1 |

## Finding → requirement coverage

> **M0 baseline step 1 (2026-12-09):** finding severities and milestones below follow the reconciled register (TEST-001 → Medium; SEC-002, TEST-003 → M1.1; ARCH-004, SEC-008, TEST-005 → M3.1). Requirement allocations are unchanged: NFR-SEC-002 and NFR-TST-001 stay allocated to M1.4, where their full-CI verification lands, although the M1.1 work (SEC-002, TEST-003, minimal CI) first satisfies them.

| Finding | Severity | Milestone | Requirements |
|---|---|---|---|
| DEF-001 | Critical | M1.1 | — (remediation tracked by finding acceptance criterion) |
| DEF-002 | Critical | M1.1 | FR-EMB-009, FR-EMB-010, FR-REVAL-005, NFR-PERF-001, NFR-SCL-001 |
| ARCH-001 | High | M1.1 | NFR-CON-002, NFR-PORT-001, NFR-REPRO-002 |
| DEF-003 | High | M1.1 | NFR-REPRO-002 |
| DEF-004 | High | M1.1 | FR-EMB-003, FR-EMB-004 |
| DEF-005 | High | M1.2 | FR-CHK-002 |
| DEF-008 | High | M1.2 | FR-KB-016, FR-OBS-010, NFR-RES-001 |
| DEF-009 | High | M1.2 | FR-KB-007, FR-KB-020 |
| DEF-010 | High | M1.2 | FR-KB-010, FR-KB-011, FR-KB-012, NFR-CON-001 |
| DEF-013 | High | M1.3 | FR-RET-001, FR-CHAT-014, FR-CHAT-015, FR-GEVAL-004, FR-OBS-005, NFR-REL-001 |
| DEF-014 | High | M1.3 | FR-CHAT-014, NFR-COST-001 |
| DEF-015 | High | M1.3 | FR-RET-002, FR-QRY-016 |
| SEC-001 | High | M1.4 | FR-KB-019, FR-RET-021, FR-MDL-014, FR-ADM-001, NFR-SEC-001, NFR-AUTHN-001, NFR-COST-001 |
| SEC-002 | High | M1.1 | NFR-SEC-002 |
| SEC-004 | High | M1.4 | NFR-SEC-003 |
| TEST-001 | Medium | M1.4 | FR-CHAT-016 |
| TEST-002 | High | M1.2 | NFR-TST-002 |
| TEST-004 | High | M1.4 | — (remediation tracked by finding acceptance criterion) |
| ARCH-003 | Medium | M2 | FR-EMB-001, FR-EMB-014, FR-MDL-001, NFR-EXT-001, NFR-PIND-001 |
| ARCH-004 | Medium | M3.1 | FR-OBS-001, FR-OBS-014, NFR-OBS-001, NFR-OBS-002 |
| DEF-006 | Medium | M1.2 | FR-CHK-002, FR-QRY-014 |
| DEF-007 | Medium | M1.2 | FR-CHK-005, FR-CHK-009, FR-CHK-013 |
| DEF-011 | Medium | M1.2 | FR-KB-004 |
| DEF-012 | Medium | M1.2 | FR-KB-004, FR-KB-016, NFR-REL-003 |
| DEF-016 | Medium | M1.3 | FR-RET-001, FR-QRY-016 |
| DEF-017 | Medium | M1.3 | FR-EMB-004, FR-EMB-006 |
| DEF-019 | Medium | M1.3 | FR-CHAT-002, NFR-COMP-001 |
| DEF-022 | Medium | M1.4 | FR-QRY-007, FR-CHAT-001, NFR-ACC-001 |
| DOC-001 | Medium | M1.4 | — (remediation tracked by finding acceptance criterion) |
| PERF-001 | Medium | M7 | FR-EMB-005, FR-OBS-009, NFR-PERF-003 |
| PERF-002 | Medium | M1.3 | FR-RET-002, NFR-PERF-001 |
| PERF-003 | Medium | M6.3 | NFR-RES-001 |
| PERF-004 | Medium | M1.3 | FR-CHAT-005, NFR-REL-002, NFR-PERF-002 |
| SEC-003 | Medium | M1.4 | FR-OBS-012, NFR-PRV-001 |
| SEC-005 | Medium | M1.4 | FR-KB-003, FR-KB-021 |
| SEC-006 | Medium | M1.4 | FR-MDL-012, FR-MDL-013, FR-ADM-003, NFR-SEC-004, NFR-TST-001 |
| SEC-007 | Medium | M1.4 | NFR-PRV-002 |
| SEC-008 | Medium | M3.1 | FR-KG-013, FR-CHAT-012, FR-SYN-006, FR-CE-007, NFR-SEC-005 |
| SEC-009 | Medium | M1.3 | FR-CHAT-015 |
| TEST-003 | Medium | M1.1 | FR-MDL-013, NFR-TST-001 |
| TEST-005 | Medium | M3.1 | FR-SYN-001, FR-REVAL-001, FR-REVAL-007 |
| ARCH-002 | Low | M1.4 | NFR-MNT-001 |
| ARCH-005 | Low | M3.2 | FR-KB-001, FR-KB-019, NFR-AUTHZ-001, NFR-TEN-001 |
| DEF-018 | Low | M1.3 | FR-MDL-009 |
| DEF-020 | Low | M1.2 | FR-KB-005, FR-SYN-001 |
| DEF-021 | Low | M1.3 | FR-CHK-010 |
| DOC-002 | Low | M2 | NFR-MNT-002 |
| DOC-003 | Low | M2 | — (remediation tracked by finding acceptance criterion) |
| SEC-010 | Low | M1.4 | — (remediation tracked by finding acceptance criterion) |
