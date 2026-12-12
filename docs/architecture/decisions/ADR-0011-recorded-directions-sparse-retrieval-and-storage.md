# ADR-0011: Recorded directions for sparse retrieval (HD-10) and object storage (HD-12)

- **Status:** Records owner-approved directions (DECISION_REGISTER §D/§E) for completeness of the M2 ADR set (roadmap M2 scope: "ADRs for HD-04/09/10/11/12"). **Nothing here is implemented in G2**, and nothing here approves an implementation selection that the register still gates.
- **Date:** 2026-12-12

## HD-10 — sparse retrieval (M8)

- **Direction:** PostgreSQL full-text search (`tsvector` + GIN, `ts_rank_cd`) as the strategy **`sparse-fts`**. It is labelled everywhere as *not BM25*.
- **FR-RET-005 (genuine BM25) is not waived.** Selecting a genuine BM25 implementation, such as a BM25 extension image change or an external engine, stays a mandatory owner decision before M8 implementation (DECISION_GATES_REMAINING §C).
- A BM25 extension would change the pinned pgvector image (HD-01, ADR-0001), so it needs its own image decision.
- The strategy registry (ADR-0005) already models retriever types, so `sparse-fts` and a later BM25 strategy are separate registered strategies with separate evaluation history.

## HD-12 — object storage (M6.1)

- **Direction:** local file system behind a `DocumentStorage` interface; no MinIO.
- Originals and extracted text are stored under a configured root, keyed by KB id and content hash. There is no path derived from user-supplied names (path traversal is prevented by construction).
- Implemented in M6.1. G2 only fixes the interface name and the KB-scoped key layout, so that M3.2's `kb_id` is the first path segment.

## HD-17 — graph store

Not part of M2. The ADR spike (Apache AGE vs relational edge tables) is approved **before M10.1** (DECISION_GATES_REMAINING §C).
