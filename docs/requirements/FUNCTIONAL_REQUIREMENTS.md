# Functional Requirements

> **Status:** M0 deliverable — PROPOSED, pending human review. Generated from the M0 register data; edit the JSON/CSV source registers and regenerate rather than editing tables by hand.
> **Baseline:** branch `cleanup/blog-prep` @ `cc3a174` + uncommitted working tree (see BUILD_AND_TEST_BASELINE.md).

Priorities: **MUST** / **SHOULD** / **COULD**. Numeric targets marked *proposed* or *calibrate* become binding only after baseline calibration (M3.1/M4) and human approval. Each requirement's acceptance criterion has the identifier `AC-<requirement id>`; metric definitions are in [EVALUATION_METRIC_CATALOG.md](EVALUATION_METRIC_CATALOG.md).

Machine-readable: [functional_requirements.json](functional_requirements.json), [functional_requirements.csv](functional_requirements.csv).

**Totals:** 220 requirements (MUST 166, SHOULD 47, COULD 7).

## D1 Knowledge base and document management (`FR-KB`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-KB-001 | **Multiple knowledge bases** — The system shall support creating, listing, renaming and archiving multiple knowledge bases (KBs), each with an isolated document and index scope. | MUST | Two KBs with disjoint corpora: 100 queries scoped to KB A return 0 chunks from KB B. | M6.1 | CAP-KB-01 | ARCH-005 |
| FR-KB-002 | **Collections within a knowledge base** — The system shall allow grouping documents into named collections inside a KB and filtering retrieval by collection. | SHOULD | Retrieval filtered by collection returns only chunks of that collection (integration test). | M6.1 | CAP-KB-01 | — |
| FR-KB-003 | **Document upload API** — The system shall accept document uploads through an authenticated REST endpoint and return an ingestion job identifier. | MUST | Multipart upload of each supported format ≤ configured max size returns 202 + job id; job reaches READY or FAILED with reason. | M6.1 | CAP-KB-02 | SEC-005 |
| FR-KB-004 | **Folder-based ingestion (preserve)** — The existing Apache Camel folder-polling ingestion shall remain available as an ingestion channel. | MUST | Dropping a supported file in the input folder produces a READY document; regression test from M1.2 onward. | M1.2 | CAP-EX-001 | DEF-011, DEF-012 |
| FR-KB-005 | **Core formats PDF, DOCX, XLSX, Markdown, TXT** — The system shall extract text from PDF, DOCX, XLSX, Markdown and TXT documents. | MUST | Golden-file extraction tests per format (≥ 2 fixtures each) pass; extracted text never starts with U+FEFF. | M1.2 | CAP-EX-002 | DEF-020 |
| FR-KB-006 | **HTML ingestion** — The system shall ingest HTML, removing scripts, styles and navigation boilerplate. | SHOULD | Fixture pages: no script/style text in output; main-content recall ≥ calibrate. | M6.3 | CAP-KB-03 | — |
| FR-KB-007 | **OCR** — The system shall extract text from scanned PDFs and images with a local OCR engine by default. | SHOULD | Character error rate on a labelled 20-page sample ≤ proposed 5% (calibrate). | M6.3 | CAP-KB-03 | DEF-009 |
| FR-KB-008 | **Structured table extraction** — The system shall extract tables from PDF/DOCX/XLSX/HTML as structured rows with header association. | SHOULD | Cell-level accuracy on a labelled table set ≥ calibrate; header-cell linkage preserved in chunk metadata. | M6.3 | CAP-KB-03 | — |
| FR-KB-009 | **Metadata management** — The system shall store system metadata and user-defined key/value metadata per document and make it filterable. | MUST | Metadata CRUD via API; metadata filter in retrieval returns only matching documents. | M6.1 | CAP-KB-01 | — |
| FR-KB-010 | **Content hashing** — The system shall compute and store a SHA-256 hash of each document's raw bytes and of normalized extracted text. | MUST | Hash stored for 100% of documents; identical bytes under different names produce equal hashes. | M1.2 | CAP-KB-04 | DEF-010 |
| FR-KB-011 | **Duplicate detection policy** — The system shall detect duplicate content and apply a configurable policy (skip, new version, reject) with an audit record. | MUST | Each policy covered by an integration test; zero provider calls for a skipped duplicate. | M1.2 | CAP-KB-04 | DEF-010 |
| FR-KB-012 | **Document versioning** — The system shall keep versions of a document; chunks, embeddings and graph facts reference a specific version. | MUST | Re-ingesting changed content creates version n+1; retrieval defaults to latest; older versions retrievable by explicit version. | M6.1 | CAP-KB-04 | DEF-010 |
| FR-KB-013 | **Incremental ingestion** — The system shall re-process only new or changed documents. | SHOULD | Re-running ingestion on an unchanged corpus makes zero embedding calls. | M6.1 | CAP-KB-04 | — |
| FR-KB-014 | **Document deletion** — Deleting a document (or version) shall remove its chunks, embeddings, index entries and graph facts and record an audit event. | MUST | After deletion, 0 rows reference the document; queries cannot return its content; audit event present. | M6.1 | CAP-KB-02 | — |
| FR-KB-015 | **Reprocessing** — An authorized user shall be able to re-chunk and/or re-embed a document with a selected profile. | MUST | Reprocess job creates new chunk set under the selected profile; previous set retained until promotion. | M6.1 | CAP-KB-02 | — |
| FR-KB-016 | **Failed ingestion recovery** — Ingestion failures shall be recorded with error class, message and attempt count and be retryable idempotently. | MUST | Simulated transient failure then retry yields one READY document and no duplicate chunks. | M1.2 | CAP-KB-05 | DEF-012, DEF-008 |
| FR-KB-017 | **Ingestion job tracking** — The system shall expose ingestion job status (QUEUED, RUNNING, READY, FAILED) with progress. | MUST | Status endpoint reflects each state transition in an integration test. | M6.1 | CAP-KB-05 | — |
| FR-KB-018 | **Document lineage** — The system shall record lineage: source → version → extraction → chunking profile → embedding profile → index build. | SHOULD | Lineage query returns the full chain for any chunk id. | M6.1 | CAP-KB-04 | — |
| FR-KB-019 | **Document-level access control** — Access to KBs and documents shall be governed by roles/ACLs and enforced inside retrieval, not only in the UI. | MUST | User without access receives 0 chunks from protected documents across 100 probing queries (including adversarial). | M3.2 | CAP-SEC-01 | SEC-001, ARCH-005 |
| FR-KB-020 | **No-text and unsupported content handling** — Documents without extractable text or with unsupported types shall end in FAILED with an explicit reason. | MUST | Empty, whitespace-only and image-only fixtures produce FAILED/NO_EXTRACTABLE_TEXT; no READY row with 0 chunks. | M1.2 | CAP-KB-05 | DEF-009 |
| FR-KB-021 | **Ingestion safety limits** — Ingestion shall enforce configurable size, page-count and decompression-ratio limits and detect MIME type by content. | MUST | Crafted oversized/zip-bomb/mislabelled fixtures are rejected with reason codes. | M1.4 | CAP-SEC-02 | SEC-005 |

## D2 Advanced chunking (`FR-CHK`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-CHK-001 | **Fixed-size chunking** — The system shall provide fixed-size chunking (characters or tokens) as a selectable strategy. | MUST | Chunk length within configured size for 100% of chunks except the last. | M6.2 | CAP-CHK-01 | — |
| FR-CHK-002 | **Sliding-window overlap correctness** — Consecutive chunks of the same section shall overlap by the configured amount, and chunking shall not lose or duplicate content. | MUST | Property-based tests: overlap = configured ± boundary adjustment for 100% of pairs; source reconstruction exact; no overlap-only chunks. | M1.2 | CAP-EX-008 | DEF-005, DEF-006 |
| FR-CHK-003 | **Recursive chunking** — The system shall provide recursive separator-based chunking (sections → paragraphs → sentences → words). | SHOULD | Fixture docs: no chunk exceeds max size; splits occur at highest-level separator available. | M6.2 | CAP-CHK-01 | — |
| FR-CHK-004 | **Semantic chunking** — The system shall provide embedding-similarity-based semantic chunking. | SHOULD | Compared to fixed-size on the benchmark, span-level recall@5 difference reported with CI. | M6.2 | CAP-CHK-01 | — |
| FR-CHK-005 | **Sentence and paragraph-aware chunking** — The system shall split at sentence/paragraph boundaries using locale-aware boundary detection. | MUST | ≥ 99% of chunk boundaries fall on sentence or paragraph boundaries on prose fixtures. | M6.2 | CAP-CHK-01 | DEF-007 |
| FR-CHK-006 | **Structure-aware chunking** — Chunking shall respect document structure (headings, lists, tables, sheets, pages) and record section paths. | SHOULD | Chunks never span two top-level sections in fixtures; section path stored per chunk. | M6.2 | CAP-CHK-02 | — |
| FR-CHK-007 | **Parent-child chunking** — The system shall produce small child chunks for retrieval linked to larger parent chunks for context. | MUST | Every child chunk references exactly one parent; parent text contains child text. | M6.2 | CAP-CHK-02 | — |
| FR-CHK-008 | **Hierarchical chunking** — The system shall build multi-level chunk hierarchies (document → section → chunk) for hierarchical retrieval. | SHOULD | Hierarchy depth and linkage validated on fixtures. | M6.2 | CAP-CHK-02 | — |
| FR-CHK-009 | **Token-aware chunking** — Chunk sizes and token counts shall be computed with the tokenizer of the target model or a documented approximation with measured error. | MUST | Stored token_count within ±2% (or documented error) of tokenizer count on 1,000 sampled chunks. | M6.2 | CAP-CHK-01 | DEF-007 |
| FR-CHK-010 | **Versioned chunking profiles** — Chunking parameters shall be externalized into versioned profiles; no hard-coded sizes. | MUST | Changing a profile changes output without code change; profile id stored on every chunk. | M6.2 | CAP-CHK-03 | DEF-021 |
| FR-CHK-011 | **Chunking strategy comparison** — The system shall compare chunking strategies on the same corpus using span-level retrieval metrics. | MUST | Comparison report with ≥ 2 strategies and confidence intervals produced by the evaluation framework. | M6.2 | CAP-EXP-01 | — |
| FR-CHK-012 | **Chunk provenance and visualization** — Each chunk shall carry source offsets (char/page/sheet/cell) and be viewable highlighted in its source. | SHOULD | For 100% of chunks, offsets map back to the identical source text. | M6.2 | CAP-CHK-03 | — |
| FR-CHK-013 | **Unicode-safe boundaries** — Chunk boundaries shall never split surrogate pairs or grapheme clusters. | MUST | Fuzz test with 10k random Unicode strings: 0 invalid boundaries. | M1.2 | CAP-EX-007 | DEF-007 |
| FR-CHK-014 | **Source span offsets for evaluation** — Every chunk shall store start/end offsets into the normalized document text. | MUST | Offsets present for 100% of chunks; text[start:end] equals chunk text minus documented normalization. | M3.1 | CAP-CHK-03 | — |

## D3 Embedding engineering (`FR-EMB`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-EMB-001 | **Multiple embedding providers** — Embeddings shall be produced through a provider-independent adapter interface. | MUST | Two providers (one cloud, one local) pass the same adapter contract test suite. | M7 | CAP-EMB-01 | ARCH-003 |
| FR-EMB-002 | **Local and cloud embedding models** — The system shall support local (e.g. Ollama/Sentence Transformers) and cloud embedding models. | MUST | Local-only profile ingests and retrieves the synthetic corpus with zero outbound provider calls. | M7 | CAP-EMB-01 | — |
| FR-EMB-003 | **Configurable dimensions** — Embedding dimension shall be configurable per profile (including Matryoshka-style reduced dimensions). | MUST | Profiles at 768/1536/3072 dims ingest and retrieve; dimension mismatch fails fast with classified error. | M7 | CAP-EMB-02 | DEF-004 |
| FR-EMB-004 | **Versioned embedding profiles** — Every stored embedding shall reference an immutable embedding profile (provider, model, version, dims, normalization, task type). | MUST | 100% of embeddings carry a profile id; changing a profile requires a new id. | M3.1 | CAP-EMB-02 | DEF-004, DEF-017 |
| FR-EMB-005 | **Batch embeddings** — The system shall batch embedding requests with bounded concurrency and provider-aware rate limiting. | MUST | Throughput improvement on the benchmark corpus reported; 429 handling verified with a stub. | M7 | CAP-EMB-01 | PERF-001 |
| FR-EMB-006 | **Embedding normalization** — Vectors shall be unit-normalized (or verified) at write and query time when the similarity metric assumes it. | MUST | Stored and query vectors have L2 norm 1 ± 1e-3 (test). | M1.3 | CAP-EMB-02 | DEF-017 |
| FR-EMB-007 | **Embedding cache** — The system shall cache embeddings by (profile id, content hash). | SHOULD | Re-embedding unchanged content performs 0 provider calls; cache hit rate exported. | M7 | CAP-EMB-01 | — |
| FR-EMB-008 | **Re-embedding workflow** — The system shall re-embed a corpus into a new index side by side and switch atomically with rollback. | MUST | Blue/green switch with zero failed queries during switch in a load test; rollback restores previous profile. | M7 | CAP-EMB-03 | — |
| FR-EMB-009 | **Exact and approximate search** — Retrieval shall support exact and ANN search per profile and report ANN recall against exact. | MUST | ANN recall@10 vs exact reported per index build; exact mode selectable per request for evaluation. | M7 | CAP-EMB-03 | DEF-002 |
| FR-EMB-010 | **Vector index optimization** — Index type and parameters (HNSW m/ef, halfvec, quantization) shall be configurable and benchmarked. | MUST | Index builds successfully for all supported profiles; benchmark of recall vs latency for ≥ 3 settings. | M1.1 | CAP-EMB-03 | DEF-002 |
| FR-EMB-011 | **Embedding model comparison** — The system shall compare embedding profiles with the evaluation framework. | MUST | Comparison report for ≥ 2 profiles with CIs. | M7 | CAP-EXP-01 | — |
| FR-EMB-012 | **Optional embedding fine-tuning** — The system may fine-tune embedding models on approved training data, gated by evaluation. | COULD | Fine-tuned candidate promoted only after passing regression gates and human approval. | M15 | CAP-MDL-03 | — |
| FR-EMB-013 | **Embedding visualization** — The system should visualize embeddings (2-D projections) with metadata coloring. | COULD | Vector Explorer renders projections for ≤ 50k points within proposed 5 s (calibrate). | M7 | CAP-EMB-04 | — |
| FR-EMB-014 | **Task-type-aware embeddings** — Where supported, document and query embeddings shall use the provider's document/query task types. | SHOULD | Profile records task types; evaluation shows effect on recall. | M7 | CAP-EMB-02 | ARCH-003 |

## D4 Advanced retrieval strategies (`FR-RET`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-RET-001 | **Preserve Basic Vector RAG** — The existing Basic Vector RAG shall remain available, with defects fixed, as a benchmark strategy with a stable configuration id. | MUST | `basic-vector-v1` executes through the strategy registry; contract tests for `/api/rag/v1/ask` pass. | M1.3 | CAP-EX-018 | DEF-013, DEF-016 |
| FR-RET-002 | **Preserve Enhanced Vector RAG** — The existing Enhanced Vector RAG (adjacent chunks, dedup, context budget) shall remain available as a benchmark strategy. | MUST | `enhanced-vector-v1` executes through the registry; `/ask-enhanced` contract tests pass. | M1.3 | CAP-EX-019 | DEF-015, PERF-002 |
| FR-RET-003 | **Dense retrieval** — Dense vector retrieval shall support top-K, thresholds, metadata filters and KB scope. | MUST | Dense strategy passes retrieval unit/integration tests and reports metrics in M3 baseline. | M3.1 | CAP-RET-01 | — |
| FR-RET-004 | **Sparse retrieval** — The system shall support sparse lexical retrieval. | MUST | Sparse strategy returns ranked results with scores; evaluated against dense on the benchmark. | M8 | CAP-RET-02 | — |
| FR-RET-005 | **BM25** — Sparse retrieval shall provide BM25 (or a documented equivalent ranking) with configurable parameters. | MUST | BM25 ranking matches a reference implementation on a fixture within tolerance. | M8 | CAP-RET-02 | — |
| FR-RET-006 | **Hybrid search** — The system shall fuse dense and sparse results (RRF/weighted). | MUST | Hybrid strategy evaluated vs dense and sparse with CIs. | M8 | CAP-RET-02 | — |
| FR-RET-007 | **Hierarchical RAG** — The system shall retrieve over hierarchical chunk structures (summaries → sections → chunks). | SHOULD | Hierarchical strategy evaluated on multi-section questions. | M9 | CAP-RET-03 | — |
| FR-RET-008 | **Parent-child retrieval** — Retrieve on child chunks and return parent context within the token budget. | MUST | Strategy returns parents for matched children; budget respected. | M9 | CAP-RET-03 | — |
| FR-RET-009 | **Metadata filtering** — Retrieval shall accept metadata filters (KB, collection, document, tags, dates). | MUST | Filtered queries return only matching chunks (property tests). | M8 | CAP-RET-01 | — |
| FR-RET-010 | **Graph RAG local search** — Entity-centric local search over the knowledge graph with linked text evidence. | MUST | Local search strategy evaluated on graph question set. | M11 | CAP-KG-02 | — |
| FR-RET-011 | **Graph RAG global search** — Community-summary-based global search for corpus-level questions. | MUST | Global search strategy evaluated on summarization questions. | M11 | CAP-KG-02 | — |
| FR-RET-012 | **Multi-hop graph retrieval** — Bounded multi-hop traversal returning paths with provenance. | MUST | Path accuracy reported on multi-hop set; hop/time limits enforced. | M11 | CAP-KG-02 | — |
| FR-RET-013 | **Vector-guided graph traversal** — Seed graph traversal from vector-retrieved entities/chunks. | SHOULD | Strategy evaluated vs pure graph and pure vector. | M12 | CAP-KG-03 | — |
| FR-RET-014 | **Hybrid graph-vector search** — Fuse graph and vector evidence into one ranked context. | MUST | Hybrid graph-vector strategy evaluated with CIs. | M12 | CAP-KG-03 | — |
| FR-RET-015 | **Adaptive RAG** — Route queries to strategies based on classified intent/complexity. | MUST | Router accuracy and end-to-end quality/cost vs fixed strategies reported. | M13 | CAP-RET-04 | — |
| FR-RET-016 | **Corrective RAG** — Assess retrieved evidence quality and trigger corrective retrieval (rewrite, expand, alternate source). | MUST | Corrective loop bounded (max iterations); quality delta reported. | M13 | CAP-RET-04 | — |
| FR-RET-017 | **Self-reflective RAG** — Critique and revise answers against evidence with bounded iterations. | MUST | Faithfulness delta and added latency/cost reported. | M14 | CAP-RET-05 | — |
| FR-RET-018 | **Agentic RAG** — Tool-using agent orchestration over retrieval tools with hard limits on steps, tokens, cost and time. | MUST | Limits enforced in tests; every step traced. | M14 | CAP-RET-05 | — |
| FR-RET-019 | **Multimodal extension point** — The pipeline shall define extension points for image/table modalities. | COULD | Interface documented; no implementation required before M19. | post-M19 | CAP-RET-06 | — |
| FR-RET-020 | **Strategy registry** — Every retrieval strategy shall be independently configurable (versioned config), executable via API and measurable by the evaluation framework. | MUST | Registry lists strategies; each runs via one API and via the evaluation runner with the same config id. | M3.1 | CAP-RET-01 | — |
| FR-RET-021 | **Scoped and authorized retrieval** — Every retrieval shall be scoped to KBs the caller may access. | MUST | Authorization tests (see FR-KB-019) pass for every strategy. | M3.2 | CAP-SEC-01 | SEC-001 |

## D5 Query optimization and reranking (`FR-QRY`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-QRY-001 | **Query rewriting** — LLM-based query rewriting as an optional pipeline stage. | MUST | Stage toggleable; effect on recall reported. | M9 | CAP-QRY-01 | — |
| FR-QRY-002 | **Query expansion** — Lexical/semantic query expansion. | SHOULD | Effect on recall reported. | M9 | CAP-QRY-01 | — |
| FR-QRY-003 | **Query decomposition** — Decompose complex questions into sub-queries. | MUST | Multi-hop recall delta reported. | M9 | CAP-QRY-01 | — |
| FR-QRY-004 | **Multi-query generation** — Generate N query variants and fuse results. | SHOULD | Recall/cost trade-off reported. | M9 | CAP-QRY-01 | — |
| FR-QRY-005 | **HyDE** — Hypothetical document embeddings as an optional stage. | SHOULD | Effect reported; disabled by default until evidence supports. | M9 | CAP-QRY-01 | — |
| FR-QRY-006 | **Step-back prompting** — Generate a more general step-back query. | COULD | Effect reported. | M9 | CAP-QRY-01 | — |
| FR-QRY-007 | **Conversational contextualization** — Rewrite follow-up questions into standalone queries using conversation history. | MUST | Follow-up question set: standalone rewrite accuracy ≥ calibrate; retrieval recall within 5% of manually rewritten queries (proposed). | M9 | CAP-QRY-01 | DEF-022 |
| FR-QRY-008 | **Query intent classification** — Classify intent/complexity for routing. | MUST | Classifier accuracy on labelled set ≥ calibrate. | M13 | CAP-RET-04 | — |
| FR-QRY-009 | **Reciprocal Rank Fusion** — RRF fusion with configurable k. | MUST | Matches reference RRF on fixtures. | M8 | CAP-RET-02 | — |
| FR-QRY-010 | **Weighted score fusion** — Normalized weighted score fusion. | SHOULD | Matches reference on fixtures; weights versioned. | M8 | CAP-RET-02 | — |
| FR-QRY-011 | **Cross-encoder reranking** — Rerank candidates with a cross-encoder (local or provider). | MUST | nDCG@10 delta vs no rerank reported; latency budget respected. | M9 | CAP-QRY-02 | — |
| FR-QRY-012 | **Maximal Marginal Relevance** — MMR diversification with configurable lambda. | SHOULD | Redundancy metric decreases without recall loss beyond tolerance. | M9 | CAP-QRY-02 | — |
| FR-QRY-013 | **Context compression** — Extractive/abstractive compression of retrieved context. | SHOULD | Token reduction and faithfulness impact reported. | M9 | CAP-QRY-02 | — |
| FR-QRY-014 | **Context deduplication (preserve)** — Exact and near-duplicate chunk removal before generation. | MUST | No duplicate (document, chunk) and no near-duplicate above similarity threshold in context (unit tests). | M1.3 | CAP-EX-020 | DEF-006 |
| FR-QRY-015 | **Dynamic top-K** — Choose K per query from score distribution/intent. | SHOULD | Quality/cost vs fixed K reported. | M13 | CAP-QRY-02 | — |
| FR-QRY-016 | **Token budgeting** — Context assembly shall be budgeted in tokens and admit evidence in rank order. | MUST | Prompt token count ≤ budget for 100% of benchmark queries; higher-ranked evidence never displaced by adjacent context. | M1.3 | CAP-EX-021 | DEF-015, DEF-016 |

## D6 Knowledge graph and Graph RAG (`FR-KG`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-KG-001 | **Knowledge graph construction pipeline** — Build a versioned knowledge graph from ingested document versions. | MUST | Graph build job completes on benchmark corpus; build manifest recorded. | M10.1 | CAP-KG-01 | — |
| FR-KG-002 | **Entity extraction** — Extract typed entities with source spans. | MUST | Entity P/R/F1 reported against validated gold (FR-GREVAL-001). | M10.1 | CAP-KG-01 | — |
| FR-KG-003 | **Relationship extraction** — Extract typed relationships with source spans. | MUST | Relationship P/R/F1 reported. | M10.1 | CAP-KG-01 | — |
| FR-KG-004 | **Entity resolution** — Merge co-referent entities with explainable rules/scores. | MUST | Entity-resolution accuracy reported; merges reversible. | M10.2 | CAP-KG-01 | — |
| FR-KG-005 | **Ontology management** — Versioned ontology of entity/relationship types and constraints. | MUST | Extraction rejects types not in the active ontology version. | M10.2 | CAP-KG-04 | — |
| FR-KG-006 | **Relationship validation** — Validate relationships against ontology constraints and evidence. | MUST | Invalid relationships flagged; validation rate reported. | M10.2 | CAP-KG-04 | — |
| FR-KG-007 | **Source provenance** — Every node/edge shall link to document version and span. | MUST | 100% of facts have provenance; provenance accuracy measured. | M10.1 | CAP-KG-01 | — |
| FR-KG-008 | **Graph versioning** — Graph snapshots versioned and tied to corpus and extractor versions. | MUST | Queries can target a graph version; diff between versions available. | M10.2 | CAP-KG-04 | — |
| FR-KG-009 | **Incremental graph updates** — Update the graph for changed/deleted document versions only. | SHOULD | Deleting a document removes its sole-provenance facts. | M10.2 | CAP-KG-04 | — |
| FR-KG-010 | **Community detection** — Detect communities (e.g. Leiden) for global search. | MUST | Communities computed; stability across runs reported. | M11 | CAP-KG-02 | — |
| FR-KG-011 | **Community summarization** — Summarize communities with provenance. | MUST | Community summary faithfulness measured. | M11 | CAP-KG-02 | — |
| FR-KG-012 | **Hybrid lexical-vector-graph retrieval** — Fuse lexical, vector and graph evidence. | SHOULD | Evaluated vs two-way hybrids. | M12 | CAP-KG-03 | — |
| FR-KG-013 | **Safe text-to-Cypher** — Text-to-Cypher shall be read-only, validated against an allow-list, parameterized and limited in time/rows/hops. | MUST | Adversarial suite: 0 write/procedure executions; limits enforced. | M11 | CAP-KG-02 | SEC-008 |
| FR-KG-014 | **Interactive graph visualization** — Explore entities, relationships, communities and provenance. | SHOULD | Explorer renders ≤ 5k nodes interactively (calibrate). | M10.1 | CAP-KG-05 | — |
| FR-KG-015 | **Graph impact analysis** — Show which answers/evaluations depend on changed facts. | COULD | Impact report for a document change lists affected facts and dataset items. | M12 | CAP-KG-05 | — |
| FR-KG-016 | **Graph consistency checks** — Detect orphan nodes, constraint violations and conflicting facts. | MUST | Consistency report generated per build; violations block promotion above threshold. | M10.2 | CAP-KG-04 | — |

## D7 Model and prompt management (`FR-MDL`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-MDL-001 | **Provider-independent model integration** — Generation, embedding, extraction, reranking and judging go through provider-agnostic interfaces. | MUST | Contract tests run against ≥ 2 adapters per role. | M7 | CAP-MDL-01 | ARCH-003 |
| FR-MDL-002 | **Google Gemini adapter (preserve)** — Gemini remains supported for generation and embeddings. | MUST | Gemini adapter passes contract tests with recorded responses (no live calls in CI). | M1.3 | CAP-MDL-01 | — |
| FR-MDL-003 | **OpenAI adapter** — Support OpenAI models. | SHOULD | Contract tests with recorded fixtures. | M7 | CAP-MDL-01 | — |
| FR-MDL-004 | **Azure OpenAI adapter** — Support Azure OpenAI. | SHOULD | Contract tests with recorded fixtures. | M7 | CAP-MDL-01 | — |
| FR-MDL-005 | **Ollama adapter** — Support local models via Ollama. | MUST | Local profile end-to-end on synthetic corpus with zero cloud calls. | M7 | CAP-MDL-01 | — |
| FR-MDL-006 | **Extensible adapters** — New providers added via adapter SPI without core changes. | SHOULD | Sample adapter added in a separate module. | M7 | CAP-MDL-01 | — |
| FR-MDL-007 | **Independent model roles** — Separate model selection for generation, embedding, extraction, reranking and evaluation. | MUST | Pipeline config selects each role independently; judge ≠ generator enforced optionally. | M7 | CAP-MDL-01 | — |
| FR-MDL-008 | **Model registry** — Registry of model configurations with versions and status (candidate, approved, retired). | MUST | Every run references a registered model config id. | M3.1 | CAP-MDL-02 | — |
| FR-MDL-009 | **Prompt registry** — Versioned prompt templates with rendering tests. | MUST | Every run references a prompt version; rendering snapshot tests. | M3.1 | CAP-MDL-02 | DEF-018 |
| FR-MDL-010 | **Model configuration versioning** — Immutable versions for model parameters (temperature, max tokens, etc.). | MUST | Changing parameters creates a new version. | M3.1 | CAP-MDL-02 | — |
| FR-MDL-011 | **Prompt versioning** — Immutable prompt versions with diff. | MUST | Diff view and history available. | M3.1 | CAP-MDL-02 | — |
| FR-MDL-012 | **Local-only execution profile** — A profile that runs the full stack without any outbound cloud calls. | MUST | Network-deny test: full pipeline passes with 0 outbound connections to providers. | M7 | CAP-MDL-04 | SEC-006 |
| FR-MDL-013 | **Explicit cloud-usage authorization** — Cloud provider calls require an explicit enabling flag; disabled by default in test/CI. | MUST | Tests and CI run with cloud disabled; enabling requires configuration + audit entry. | M1.4 | CAP-MDL-04 | SEC-006, TEST-003 |
| FR-MDL-014 | **Cost and token budgets** — Per-request, per-run and per-period token/cost budgets with enforcement. | MUST | Exceeding a budget aborts with BUDGET_EXCEEDED; usage metrics exported. | M3.1 | CAP-MDL-04 | SEC-001 |
| FR-MDL-015 | **Model lifecycle and optional fine-tuning** — Track training data, runs and artifacts for fine-tuned models. | COULD | Fine-tuning run reproducible from recorded config/data versions. | M15 | CAP-MDL-03 | — |
| FR-MDL-016 | **Candidate promotion and rollback** — Promote model/prompt/index candidates only after gates and human approval; one-step rollback. | MUST | Promotion blocked on failed gate; rollback restores previous version in one action. | M15 | CAP-MDL-03 | — |

## D8 RAG chat and pipeline engineering (`FR-CHAT`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-CHAT-001 | **Chat with selectable pipeline** — Users select a registered pipeline/strategy per conversation or message. | MUST | UI and API allow strategy selection; response states strategy id. | M3.1 | CAP-CHAT-01 | DEF-022 |
| FR-CHAT-002 | **Structured citations** — Answers include structured citations (document, version, chunk, span, score). | MUST | Citation precision measurable; 100% of citations resolve to stored spans. | M3.1 | CAP-CHAT-02 | DEF-019 |
| FR-CHAT-003 | **Evidence inspection** — Users inspect retrieved evidence, scores and why it was included/excluded. | MUST | Inspector shows candidate list, filters, budget decisions for a trace id. | M3.1 | CAP-CHAT-02 | — |
| FR-CHAT-004 | **Retrieval score visualization** — Visualize score distributions and fusion contributions. | SHOULD | Charts render for any trace. | M9 | CAP-CHAT-02 | — |
| FR-CHAT-005 | **Streaming responses** — Stream generated tokens to the client (SSE). | SHOULD | Time-to-first-token metric exported; UI renders incrementally. | M3.1 | CAP-CHAT-01 | PERF-004 |
| FR-CHAT-006 | **Conversation-aware retrieval** — Use conversation context for retrieval (with FR-QRY-007). | MUST | Follow-up set evaluated. | M9 | CAP-CHAT-01 | — |
| FR-CHAT-007 | **Visual pipeline designer** — Compose pipelines visually from registered stages; output is a versioned config. | SHOULD | Designer saves configs that validate against the schema and execute. | M13 | CAP-CHAT-03 | — |
| FR-CHAT-008 | **Versioned pipeline configurations** — Pipelines defined declaratively and versioned. | MUST | Every execution references a pipeline config version. | M3.1 | CAP-CHAT-03 | — |
| FR-CHAT-009 | **Pipeline execution history** — Persist execution traces (stages, inputs, outputs, timings, costs). | MUST | Trace retrievable by id for 100% of requests (sampling configurable). | M3.1 | CAP-OBS-02 | — |
| FR-CHAT-010 | **Side-by-side pipeline comparison** — Run the same question through ≥ 2 pipelines and compare. | SHOULD | UI shows both answers, evidence and metrics. | M4 | CAP-EXP-01 | — |
| FR-CHAT-011 | **Bounded adaptive/agentic execution** — Adaptive and agentic pipelines enforce max steps, tokens, cost and wall-clock time. | MUST | Limit-violation tests terminate with a classified error. | M13 | CAP-RET-04 | — |
| FR-CHAT-012 | **Answer grounding** — Answers constrained to evidence with explicit grounding instructions and delimited context. | MUST | Faithfulness above approved threshold on the benchmark. | M3.1 | CAP-EX-022 | SEC-008 |
| FR-CHAT-013 | **Answer verification** — Verify claims against evidence before returning (optional stage). | SHOULD | Unsupported-claim rate reduction reported. | M14 | CAP-RET-05 | — |
| FR-CHAT-014 | **Deterministic abstention** — When evidence is insufficient, return a deterministic abstention without an extra LLM call. | MUST | 0 LLM calls on NO_EVIDENCE; abstention accuracy measured on unanswerable set. | M1.3 | CAP-EX-024 | DEF-013, DEF-014 |
| FR-CHAT-015 | **Technical failure transparency** — Technical failures are reported with classified error codes, never as abstentions. | MUST | Error-class test matrix passes (8 classes). | M1.3 | CAP-EX-027 | DEF-013, SEC-009 |
| FR-CHAT-016 | **Preserve existing Angular chat** — The existing chat UI remains functional and is extended, not replaced. | MUST | Existing chat flow passes E2E smoke test at every milestone. | M1.4 | CAP-EX-029 | TEST-001 |

## D9 Synthetic dataset generation (`FR-SYN`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-SYN-001 | **Extend existing synthetic-data assets** — Existing documents, questions and expected sources are preserved, cleaned (BOM) and versioned as dataset v1. | MUST | Dataset v1 schema-validates; ids unchanged; README schema matches data. | M1.2 | CAP-EX-033 | DEF-020, TEST-005 |
| FR-SYN-002 | **Synthetic document generation** — Generate synthetic documents from templates/LLMs with recorded prompts, seeds and model versions. | MUST | Generation reproducible from manifest; no real PII (scanner check). | M5 | CAP-SYN-01 | — |
| FR-SYN-003 | **Query generation from source documents** — Generate questions grounded in specific spans. | MUST | Each generated question links to ≥ 1 validated span. | M5 | CAP-SYN-01 | — |
| FR-SYN-004 | **Graph-based question generation** — Generate multi-hop questions from graph paths. | SHOULD | Each question links to a validated path. | M11 | CAP-SYN-01 | — |
| FR-SYN-005 | **Question taxonomy coverage** — Datasets cover single-hop, multi-hop, cross-document, comparison, summarization, temporal, ambiguous, paraphrased and unanswerable questions. | MUST | Each category has ≥ proposed 20 validated items in the golden set (calibrate by corpus size). | M5 | CAP-SYN-02 | — |
| FR-SYN-006 | **Adversarial and prompt-injection cases** — Include adversarial queries and injected documents. | MUST | ≥ 30 validated injection cases across direct/indirect vectors. | M5 | CAP-SYN-02 | SEC-008 |
| FR-SYN-007 | **Reference annotations** — Each item carries expected answer, expected evidence spans, expected source ids and (when applicable) expected graph entities/relationships. | MUST | Schema validation: 100% of answerable items have spans and sources; graph items have entities/relations. | M5 | CAP-SYN-02 | — |
| FR-SYN-008 | **Dataset validation** — Automated schema/consistency checks plus human validation workflow. | MUST | Invalid items blocked from golden status. | M5 | CAP-SYN-03 | — |
| FR-SYN-009 | **Human annotation** — Annotation UI with inter-annotator agreement tracking. | SHOULD | Agreement (Cohen's κ) reported per batch. | M5 | CAP-SYN-03 | — |
| FR-SYN-010 | **Dataset versioning** — Immutable dataset versions with content hashes. | MUST | Evaluation runs reference dataset version + hash. | M4.1 | CAP-SYN-03 | — |
| FR-SYN-011 | **Golden datasets** — Curated, human-approved golden sets. | MUST | Golden promotion requires approval record. | M5 | CAP-SYN-03 | — |
| FR-SYN-012 | **Protected holdout datasets** — Holdout sets inaccessible to tuning workflows and visible only to gate runs. | MUST | Access-control test: experiment/tuning jobs cannot read holdout; access audited. | M5 | CAP-SYN-03 | — |
| FR-SYN-013 | **Dataset import/export** — Import/export in JSONL/CSV with schema. | SHOULD | Round-trip export/import preserves hash. | M5 | CAP-SYN-03 | — |
| FR-SYN-014 | **Benchmark contamination prevention** — Detect overlap between holdout items and prompts/training data; forbid tuning on holdout. | MUST | Contamination check runs before promotion; violations block. | M5 | CAP-SYN-03 | — |

## D10 Retrieval evaluation (`FR-REVAL`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-REVAL-001 | **Deterministic retrieval metric suite** — Compute Recall@k, Precision@k, MRR, nDCG@k and Hit Rate@k from validated relevance judgments. | MUST | Metric implementations match hand-computed fixtures exactly (see EVALUATION_METRIC_CATALOG). | M4.1 | CAP-EVAL-01 | TEST-005 |
| FR-REVAL-002 | **Context relevance, coverage, precision, recall** — Compute context-level metrics with declared method (deterministic span overlap or calibrated judge). | MUST | Each metric declares method; judge-based variants calibrated (FR-GEVAL-007). | M4.2 | CAP-EVAL-01 | — |
| FR-REVAL-003 | **Evaluation granularity** — Support document-level, chunk-level and source-span-level evaluation. | MUST | Same run reports all three levels. | M4.1 | CAP-EVAL-01 | — |
| FR-REVAL-004 | **Chunking-invariant span relevance** — Span-level relevance is defined on source offsets so scores remain comparable across chunking strategies. | MUST | Re-chunking the corpus without changing retrieval quality yields span-level scores within tolerance (fixture). | M4.1 | CAP-EVAL-01 | — |
| FR-REVAL-005 | **ANN recall vs exact** — Measure approximate-search recall against exact search per index build. | MUST | Reported for every index build; gate threshold configurable. | M7 | CAP-EVAL-01 | DEF-002 |
| FR-REVAL-006 | **Reproducible evaluation runs** — Runs record code commit, configs, dataset version, model versions, seeds and environment. | MUST | Re-running a deterministic run reproduces identical metrics. | M4.1 | CAP-EVAL-02 | — |
| FR-REVAL-007 | **Baseline retrieval runner** — A retrieval-only runner over dataset v1 for Basic and Enhanced strategies. | MUST | Report generated in CI-capable mode with zero paid calls (cached/recorded query embeddings or local model). | M3.1 | CAP-EVAL-02 | TEST-005 |

## D11 Post-retrieval and generation evaluation (`FR-GEVAL`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-GEVAL-001 | **Faithfulness and unsupported claims** — Measure faithfulness, hallucination rate and unsupported-claim rate with defined claim extraction. | MUST | Judge-based metrics calibrated against ≥ 100 human-labelled claims. | M4.2 | CAP-EVAL-03 | — |
| FR-GEVAL-002 | **Answer correctness, relevance, completeness** — Measure against reference answers and key facts. | MUST | Metrics defined with denominators and edge cases; reported per category. | M4.2 | CAP-EVAL-03 | — |
| FR-GEVAL-003 | **Citation precision and completeness** — Measure whether citations support claims and whether supported claims are cited. | MUST | Deterministic span-match component + judged support component. | M4.1 | CAP-EVAL-03 | — |
| FR-GEVAL-004 | **Abstention accuracy** — Measure correct abstention on unanswerable and correct answering on answerable items. | MUST | Deterministic from response status codes; reported in M3 baseline. | M3.1 | CAP-EVAL-03 | DEF-013 |
| FR-GEVAL-005 | **Noise sensitivity** — Measure answer degradation when irrelevant/contradictory context is injected. | SHOULD | Noise-injection protocol versioned; results with CIs. | M4.2 | CAP-EVAL-03 | — |
| FR-GEVAL-006 | **Human evaluation** — Human rating workflow with rubric and agreement. | MUST | Rubric versioned; κ reported. | M5 | CAP-EVAL-03 | — |
| FR-GEVAL-007 | **LLM-as-judge calibration and versioning** — Judges are versioned (model+prompt) and calibrated against human labels; drift monitored. | MUST | Judge-human agreement reported; judge version recorded on every score. | M4.2 | CAP-EVAL-03 | — |
| FR-GEVAL-008 | **Incorrect vs insufficient evidence** — Metrics distinguish factually incorrect answers from answers limited by insufficient evidence. | MUST | Separate labels and denominators in catalog; test fixtures for both cases. | M4.2 | CAP-EVAL-03 | — |

## D12 Graph RAG evaluation (`FR-GREVAL`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-GREVAL-001 | **Graph extraction quality** — Entity and relationship precision/recall/F1 and entity-resolution accuracy against validated gold. | MUST | Reported per graph build. | M11 | CAP-EVAL-04 | — |
| FR-GREVAL-002 | **Graph retrieval quality** — Path accuracy and subgraph precision/recall. | MUST | Reported on multi-hop set. | M11 | CAP-EVAL-04 | — |
| FR-GREVAL-003 | **Graph answer quality** — Multi-hop answer accuracy, graph provenance accuracy, community summary faithfulness, temporal accuracy. | MUST | Reported with CIs. | M11 | CAP-EVAL-04 | — |
| FR-GREVAL-004 | **Graph consistency metrics** — Constraint violation rate, orphan rate, conflicting-fact rate. | MUST | Reported per build; gate thresholds configurable. | M10.2 | CAP-EVAL-04 | — |
| FR-GREVAL-005 | **Independently validated graph gold** — Gold facts, relationships and reasoning paths validated by humans independently of the extractor under test. | MUST | Validation records present for 100% of gold items. | M11 | CAP-EVAL-04 | — |

## D13 System evaluation and observability (`FR-OBS`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-OBS-001 | **Latency metrics** — Retrieval, generation and end-to-end latency with P50/P95/P99 and time-to-first-token. | MUST | Metrics exported via Micrometer/Prometheus; dashboards show percentiles. | M3.1 | CAP-OBS-01 | ARCH-004 |
| FR-OBS-002 | **Throughput** — Query and ingestion throughput metrics. | MUST | Exported and load-tested. | M3.1 | CAP-OBS-01 | — |
| FR-OBS-003 | **Retrieval diversity and redundancy** — Reproducible diversity and semantic redundancy measures. | SHOULD | Defined in metric catalog; computed by evaluation runner. | M4.2 | CAP-EVAL-01 | — |
| FR-OBS-004 | **Stability and paraphrase robustness** — Retrieval stability, answer stability and paraphrase robustness with defined protocols. | SHOULD | Protocol versioned; repeated-run results with CIs. | M4.2 | CAP-EVAL-01 | — |
| FR-OBS-005 | **Error rates by class** — Error counters per error class and stage. | MUST | Error-class metrics exported (ties to FR-CHAT-015). | M3.1 | CAP-OBS-01 | DEF-013 |
| FR-OBS-006 | **Cache hit rates** — Embedding/result cache hit rates. | SHOULD | Exported when caches exist. | M7 | CAP-OBS-01 | — |
| FR-OBS-007 | **Token consumption and cost per query** — Token usage and estimated cost per request, run and period. | MUST | Per-request usage recorded in trace; price table versioned. | M3.1 | CAP-OBS-01 | — |
| FR-OBS-008 | **Index and graph freshness** — Lag between document change and searchable index/graph. | SHOULD | Freshness metric exported. | M7 | CAP-OBS-01 | — |
| FR-OBS-009 | **Ingestion throughput** — Documents/chunks per second and failure rate. | MUST | Exported per run. | M3.1 | CAP-OBS-01 | PERF-001 |
| FR-OBS-010 | **Resource utilization** — CPU, memory, DB and connection-pool metrics. | MUST | JVM and Hikari metrics exported. | M3.1 | CAP-OBS-01 | DEF-008 |
| FR-OBS-011 | **Distributed tracing** — OpenTelemetry traces across UI → API → retrieval → providers → DB. | MUST | Single trace id spans all stages for a request. | M3.1 | CAP-OBS-02 | — |
| FR-OBS-012 | **Structured logging with redaction** — JSON logs with correlation ids and configurable redaction of queries/content. | MUST | Log-capture test: no raw query/content in default profile. | M1.4 | CAP-OBS-02 | SEC-003 |
| FR-OBS-013 | **Query execution traces** — Persisted, inspectable traces of pipeline stages (see FR-CHAT-009). | MUST | Trace Explorer displays stage timings, inputs/outputs (redacted per policy). | M3.1 | CAP-OBS-02 | — |
| FR-OBS-014 | **Health checks** — Liveness/readiness reflecting DB and provider configuration. | MUST | Readiness DOWN within 10 s of DB outage (test). | M3.1 | CAP-OBS-01 | ARCH-004 |

## D14 Experiment management (`FR-EXP`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-EXP-001 | **Versioned experiment configurations** — Experiments declared as versioned configs referencing pipeline, dataset and model versions. | MUST | Config schema validation; immutable once run. | M4.1 | CAP-EXP-01 | — |
| FR-EXP-002 | **Baseline vs candidate comparison** — Compare a candidate to an approved baseline with paired statistics. | MUST | Paired bootstrap CIs on metric deltas. | M4.1 | CAP-EXP-01 | — |
| FR-EXP-003 | **Multiple strategy comparison** — Compare ≥ 2 retrieval strategies in one experiment. | MUST | Report lists all strategies with CIs. | M4.1 | CAP-EXP-01 | — |
| FR-EXP-004 | **Online A/B testing** — Traffic-split A/B tests with guardrails. | COULD | Assignment logged; guardrail metrics stop test. | M17 | CAP-EXP-02 | — |
| FR-EXP-005 | **Ablation testing** — Toggle pipeline stages to measure contribution. | SHOULD | Ablation report per stage. | M9 | CAP-EXP-01 | — |
| FR-EXP-006 | **Hyperparameter experiments** — Grid/random sweeps with budget caps. | SHOULD | Sweep respects cost budget; results tabulated. | M9 | CAP-EXP-01 | — |
| FR-EXP-007 | **Chunking comparisons** — See FR-CHK-011. | MUST | Delivered with M6.2. | M6.2 | CAP-EXP-01 | — |
| FR-EXP-008 | **Embedding model comparisons** — See FR-EMB-011. | MUST | Delivered with M7. | M7 | CAP-EXP-01 | — |
| FR-EXP-009 | **Reranker comparisons** — Compare rerankers on same candidates. | MUST | Report with CIs. | M9 | CAP-EXP-01 | — |
| FR-EXP-010 | **Quality/latency/cost trade-off analysis** — Pareto view of quality vs latency vs cost. | MUST | Trade-off chart per experiment. | M4.2 | CAP-EXP-01 | — |
| FR-EXP-011 | **Statistical confidence intervals** — All aggregate metrics reported with CIs (bootstrap) and sample sizes. | MUST | CI present for 100% of reported aggregates. | M4.1 | CAP-EXP-01 | — |
| FR-EXP-012 | **Repeated stochastic evaluations** — Repeat non-deterministic evaluations N times and report variance. | MUST | N configurable; variance reported. | M4.2 | CAP-EXP-01 | — |
| FR-EXP-013 | **Experiment history** — Searchable history of experiments and results. | MUST | History lists runs with config/dataset/model versions. | M4.1 | CAP-EXP-01 | — |
| FR-EXP-014 | **Failure analysis** — Per-item failure drill-down with categorization. | MUST | Failed items categorized (retrieval miss, ranking, generation, abstention, error). | M4.2 | CAP-EXP-03 | — |
| FR-EXP-015 | **Benchmark report export** — Export reports (Markdown/HTML/JSON). | SHOULD | Export reproduces numbers in UI. | M4.1 | CAP-EXP-01 | — |
| FR-EXP-016 | **Reproducible experiment snapshots** — Snapshot sufficient to re-run an experiment. | MUST | Re-run from snapshot reproduces deterministic metrics exactly. | M4.1 | CAP-EVAL-02 | — |

## D15 Continuous evaluation and automated regression detection (`FR-CE`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-CE-001 | **Evaluation triggers** — Appropriate suites trigger on model retraining/fine-tuning, embedding change, re-embedding, index rebuild, corpus change, chunking change, graph change, prompt change, retrieval config change, reranker change, code change and deployment change. | MUST | Trigger matrix implemented; each trigger type covered by a test event. | M16 | CAP-CE-01 | — |
| FR-CE-002 | **Approved baselines** — Baselines are explicitly approved and versioned. | MUST | Gate compares only against an approved baseline id. | M4.1 | CAP-CE-01 | — |
| FR-CE-003 | **Candidate evaluation** — Candidates evaluated on golden + holdout suites before promotion. | MUST | Promotion record references evaluation run ids. | M16 | CAP-CE-01 | — |
| FR-CE-004 | **Absolute metric thresholds** — Configurable absolute minimums per metric. | MUST | Gate fails when below threshold (test). | M4.1 | CAP-CE-02 | — |
| FR-CE-005 | **Relative regression thresholds** — Configurable maximum regression vs baseline (with CI awareness). | MUST | Gate fails when CI lower bound of delta < −threshold. | M4.1 | CAP-CE-02 | — |
| FR-CE-006 | **Category-specific gates** — Thresholds per question category. | MUST | Category breakdown gating tested. | M16 | CAP-CE-02 | — |
| FR-CE-007 | **Security regression gates** — Prompt-injection and data-leakage suites gate promotion. | MUST | Gate fails when attack success rate exceeds threshold. | M4.2 | CAP-CE-02 | SEC-008 |
| FR-CE-008 | **Cost and latency budgets** — Gates on P95 latency and cost per query. | MUST | Gate fails on budget breach (test). | M16 | CAP-CE-02 | — |
| FR-CE-009 | **Significance and uncertainty reporting** — Gate decisions show CIs and significance. | MUST | Gate report includes CIs and sample sizes. | M4.1 | CAP-CE-02 | — |
| FR-CE-010 | **Failed candidate investigation** — Failed gates link to failure-analysis views. | MUST | Every failed gate has a drill-down link. | M16 | CAP-EXP-03 | — |
| FR-CE-011 | **Human-approved promotion** — Promotion of models, prompts, indexes and pipelines requires recorded human approval. | MUST | No promotion without approval record (test). | M16 | CAP-CE-03 | — |
| FR-CE-012 | **Canary deployment** — Canary release with automatic halt on guardrail breach. | SHOULD | Canary halts on injected regression in staging. | M19 | CAP-CE-03 | — |
| FR-CE-013 | **Rollback** — One-step rollback of model/prompt/index/pipeline versions. | MUST | Rollback drill passes. | M16 | CAP-CE-03 | — |
| FR-CE-014 | **Historical metric tracking** — Time series of gate metrics per version. | MUST | Dashboard shows history. | M17 | CAP-CE-01 | — |
| FR-CE-015 | **Alerts** — Alerts on regression, budget and error-rate thresholds. | MUST | Alert fires in test environment on injected breach. | M17 | CAP-OBS-01 | — |
| FR-CE-016 | **Human feedback** — Collect user feedback linked to traces. | SHOULD | Feedback stored with trace id; included in failure analysis. | M17 | CAP-CE-04 | — |
| FR-CE-017 | **Continuous improvement workflow** — Feedback/failures flow into dataset curation and candidate creation with approval. | SHOULD | Workflow documented and exercised once end-to-end. | M17 | CAP-CE-04 | — |
| FR-CE-018 | **No automatic escalation** — A failed evaluation never automatically triggers retraining, paid provider usage or production changes. | MUST | Policy test: failed gate produces only reports/notifications. | M4.1 | CAP-CE-02 | — |

## Administration and identity (supports WF-001, WF-028) (`FR-ADM`)

| ID | Requirement | Priority | Acceptance criterion | Milestone | Capability | Related findings |
|---|---|---|---|---|---|---|
| FR-ADM-001 | **Login and identity** — Users authenticate via OIDC (Keycloak or equivalent); registration per policy. | MUST | OIDC login flow E2E test; tokens validated by API. | M3.2 | CAP-SEC-01 | SEC-001 |
| FR-ADM-002 | **Roles and permissions administration** — Administer users, roles and KB permissions. | MUST | Role changes take effect on next request; audited. | M3.2 | CAP-SEC-01 | — |
| FR-ADM-003 | **Provider and budget administration** — Configure providers, credentials references (not values) and budgets. | MUST | Secrets never returned by API; changes audited. | M7 | CAP-MDL-04 | SEC-006 |
| FR-ADM-004 | **Audit log access** — Authorized users view audit events (ingestion, deletion, promotion, permission changes). | MUST | Audit events immutable and queryable. | M18 | CAP-SEC-03 | — |
