# Gap Analysis

> **Status:** M0 deliverable — PROPOSED, pending human review. Compares the verified baseline ([EXISTING_CAPABILITY_ASSESSMENT.md](EXISTING_CAPABILITY_ASSESSMENT.md)) with the target requirements ([FUNCTIONAL_REQUIREMENTS.md](../requirements/FUNCTIONAL_REQUIREMENTS.md), [NON_FUNCTIONAL_REQUIREMENTS.md](../requirements/NON_FUNCTIONAL_REQUIREMENTS.md)). Requirement-level traceability: [REQUIREMENTS_TRACEABILITY_MATRIX.md](../requirements/REQUIREMENTS_TRACEABILITY_MATRIX.md).

## 1. Gap by area

| Area | Baseline today | Target | Gap size | Closing milestones |
|---|---|---|---|---|
| Build & environment | Working tree does not compile; DB init fails; JDK not enforced | Reproducible build on pinned JDK; migrations; pinned DB image | **Blocking** | M1.1 |
| Knowledge bases & lifecycle | One global corpus; filename identity; no update/delete path | Multiple KBs, content-hash versions, lifecycle operations, status UI | Large | M1.2 (hash), M3.2, M6.1 |
| Ingestion & extraction | 5 formats, folder polling, archive/failure | + reason capture, retry, reprocess, safeguards, HTML/OCR/tables, true streaming | Medium | M1.2, M1.4, M6.3 |
| Chunking | Fixed-size with broken streaming overlap | Correct baseline + recursive, semantic, structural, parent/child, late chunking; experiments | Large | M1.2, M6.2 |
| Embeddings & index | 3072-d Gemini; no usable ANN index; sequential calls | Provider abstraction, batching, index strategy, shadow index, re-embedding | Large | M1.1 (index), M7 |
| Retrieval | Dense top-K + adjacency; error masking; displacement | Strategy registry; sparse, hybrid, reranking, query transformation; budgets; citations | Large | M1.3, M3.1, M8, M9 |
| Graph RAG | None | Extraction, ontology, resolution, graph and hybrid retrieval, graph evaluation | Entire | M10–M12 |
| Generation | Grounded prompt; no citations; no streaming | Citations, abstention, streaming, prompt versioning | Medium | M1.3, M3.1 |
| Adaptive / agentic | None | Routing, corrective, self-reflective, agentic with budgets | Entire | M13, M14 |
| Evaluation | 12 seed questions; no runner | Datasets, deterministic + judged metrics, synthetic queries, regression gates | Large | M3.1, M4.1, M4.2, M5 |
| Experimentation & lifecycle | None | Experiment tracking, registries, promotion/rollback | Entire | M15, M16 |
| Observability & cost | Logs + `processingTimeMs` | Traces, latency percentiles, token/cost accounting, dashboards | Large | M3.1, M17 |
| Security | None | AuthN/Z, rate limit, budgets, audit, safe logging, file safeguards | Large | M1.4 (minimum), M3.2, M18 |
| UI | Single chat screen, basic mode | Studio UI: 28 wireframes (15 required) | Large | M1.4 (fixes), M3.1+, M19 |
| CI/CD | One module, one branch | All modules, frontend, DB integration, security scans, eval gates | Medium | M1.4, M4.1, M17 |

## 2. Gaps that block measurement (must close before M4)

1. A database that initialises with a working vector index (DEF-002, HD-01).
2. Correct overlap and chunk invariants (DEF-005/006), otherwise chunking experiments measure a bug.
3. Error/abstention separation (DEF-013), otherwise failures count as "unanswerable" in evaluation.
4. Deterministic context assembly and citations (DEF-015/016, DEF-019), otherwise citation metrics are impossible.
5. Executable evaluation over the existing 12 questions (TEST-005) — first in M3.1.

## 3. Requirement coverage today

From the traceability matrix (220 functional requirements, each mapped to one primary capability):

| Mapped capability status | FRs | Examples |
|---|---|---|
| IMPLEMENTED_AND_VERIFIED | 6 | FR-KB-004 folder ingestion, FR-CHK-013 boundary splitting, FR-RET-001/002 basic and enhanced vector retrieval, FR-CHAT-012 grounding, FR-SYN-001 seed questions |
| PARTIALLY_IMPLEMENTED | 4 | FR-CHK-002 overlap, FR-QRY-016 context budget, FR-CHAT-014 unanswerable handling, FR-CHAT-015 error responses |
| IMPLEMENTED_NOT_VERIFIED | 3 | FR-KB-005 PDF extraction, FR-QRY-014 deduplication, FR-CHAT-016 chat UI |
| NOT_IMPLEMENTED | 207 | everything else |

Even the 6 verified ones carry open findings (for example DEF-015 on enhanced retrieval), so their acceptance criteria are not met until M1. The 43 NFRs are not mapped to capabilities; their status is in [NON_FUNCTIONAL_REQUIREMENTS.md](../requirements/NON_FUNCTIONAL_REQUIREMENTS.md).
