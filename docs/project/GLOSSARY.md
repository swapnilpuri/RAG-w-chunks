# Glossary

> **Status:** M0 deliverable — PROPOSED, pending human review.

| Term | Meaning in this project |
|---|---|
| **Abstention** | The system declines to answer because evidence is insufficient, and says so explicitly. Distinct from a technical failure. |
| **Adjacent-chunk enrichment** | Adding chunk N−1 and N+1 around a retrieved chunk N (existing "Enhanced RAG"). |
| **Agentic RAG** | Retrieval driven by an agent that plans, calls tools (search, graph, calculators) and iterates under a budget. |
| **ANN** | Approximate nearest-neighbour search (e.g. HNSW, IVFFlat). |
| **Binary quantization** | Representing each vector dimension as one bit for a fast candidate search, followed by exact re-ranking. |
| **Capability (CAP-EX / CAP-xxx)** | A unit of system behaviour tracked in [CAPABILITY_REGISTER.md](../requirements/CAPABILITY_REGISTER.md). `CAP-EX-*` exist today; others are targets. |
| **Capability status** | IMPLEMENTED_AND_VERIFIED, IMPLEMENTED_NOT_VERIFIED, PARTIALLY_IMPLEMENTED, DOCUMENTED_ONLY, NOT_IMPLEMENTED, BLOCKED, NOT_APPLICABLE. |
| **Chunk** | A contiguous span of extracted document text that is embedded and retrieved as a unit. |
| **Chunk overlap** | Characters repeated at the start of chunk N+1 from the end of chunk N, configured as 200 in the baseline (broken in streaming mode, DEF-005). |
| **Citation** | A reference from an answer statement to a document, chunk and span. |
| **Context budget** | The maximum size (characters or tokens) of retrieved text placed in the prompt. |
| **Corrective RAG** | A pipeline that grades retrieved evidence and re-retrieves or abstains when evidence is weak. |
| **Dataset (evaluation)** | A versioned set of questions with gold answers and gold evidence spans. |
| **Distance operator `<#>`** | pgvector negative inner product. The baseline computes similarity = −distance = dot product. |
| **Document identity** | How a document is recognised as the same document. Currently the filename (DEF-010); proposed: knowledge base + content hash + logical name. |
| **Error masking** | Reporting a technical failure as an ordinary "no information" answer (DEF-013). |
| **Faithfulness** | Degree to which answer statements are supported by the supplied context. |
| **Finding** | A defect (DEF), security issue (SEC), architecture issue (ARCH), performance issue (PERF), test gap (TEST) or documentation issue (DOC) in [FINDINGS_REGISTER.md](../assessment/FINDINGS_REGISTER.md). |
| **Graph RAG** | Retrieval over an entity/relationship graph built from the corpus, optionally combined with vector retrieval. |
| **halfvec** | pgvector 16-bit float vector type; indexable up to 4000 dimensions. |
| **HD-nn** | Human decision required, listed in [M0_HUMAN_REVIEW.md](../milestones/M0/M0_HUMAN_REVIEW.md). |
| **HNSW** | Hierarchical Navigable Small World graph index for ANN search. pgvector limits `vector` HNSW indexes to 2000 dimensions. |
| **Hybrid search** | Combining sparse (keyword/BM25/FTS) and dense (vector) retrieval, typically with reciprocal rank fusion. |
| **Knowledge base (KB)** | A named, access-controlled collection of documents with its own chunking/embedding/index configuration. Not present today (ARCH-005). |
| **LLM judge** | A model used to score answers (e.g. faithfulness); must be calibrated against human labels. |
| **MRR** | Mean reciprocal rank of the first relevant result. |
| **nDCG@K** | Normalized discounted cumulative gain at rank K. |
| **Recall@K** | Fraction of gold evidence spans found in the top K retrieved chunks. |
| **Relevance rule v1** | A retrieved chunk counts as relevant if it overlaps a gold evidence span by at least max(50 % of the gold span, 200 characters). Defined in the metric catalog. |
| **Reranking** | Re-scoring retrieved candidates with a stronger model (cross-encoder or LLM). |
| **Shadow index** | A new index built alongside the live one and evaluated before switching traffic. |
| **Strategy (retrieval strategy)** | A named, versioned retrieval/generation pipeline configuration registered in the strategy registry. |
| **Synthetic query** | A question generated from the corpus (with provenance) to extend evaluation coverage. |
| **Verification status** | VERIFIED_RUNTIME (observed by running code), VERIFIED_STATIC (confirmed by reading code/config), NOT_VERIFIED, BLOCKED. |
