# Evaluation Metric Catalog

> **Status:** M0 deliverable — PROPOSED, pending human review. Generated from the M0 register data; edit the JSON/CSV source registers and regenerate rather than editing tables by hand.
> **Baseline:** branch `cleanup/blog-prep` @ `cc3a174` + uncommitted working tree (see BUILD_AND_TEST_BASELINE.md).

## Shared definitions

**Evidence unit.** A gold evidence span is `(document_id, document_version, start_offset, end_offset)` over the normalized extracted text (FR-CHK-014). Gold spans are validated by a human (FR-SYN-008) and stored in the dataset version.

**Relevance (span level, default).** A retrieved chunk is *relevant* to an item if its character interval overlaps a gold span by at least `max(50% of the gold span, 200 characters)` (proposed; versioned as `relevance-rule-v1`). Each gold span can be credited once (first, highest-ranked match), so splitting evidence across more chunks cannot inflate Recall. Because the rule operates on source offsets, scores stay comparable when the chunking strategy changes (FR-REVAL-004).

**Relevance (document level).** A retrieved chunk is relevant if its document is listed in `expected_sources`. This is the only level computable for dataset v1 (existing 12 questions) until spans are annotated in M5.

**Relevance (chunk level).** Judgments bound to a specific chunking profile version; valid only for experiments that keep that profile.

**Graded relevance.** 2 = primary evidence, 1 = supporting evidence, 0 = not relevant (used by nDCG).

**Atomic claim.** A single verifiable proposition extracted from an answer by the versioned claim-extraction prompt/model.

**Supported (entailed) claim.** A claim entailed by at least one span of the provided context, as judged by the versioned judge (calibrated against human labels, MET-G-012).

**Unsupported claim.** A claim not entailed by the context. An unsupported claim that is *also* contradicted by or absent from the reference is a *hallucination*; an unsupported claim consistent with the reference is *ungrounded but correct* (still counted as unsupported).

**Factually incorrect vs insufficient evidence.** *Incorrect*: the answer asserts something contradicting the reference. *Insufficient evidence*: the answer omits or hedges required facts that were not present in the final context (a retrieval failure, measured by MET-G-013), or correctly abstains.

**Response status.** Every response carries `ANSWERED`, `ABSTAINED` or `ERROR` (+ error class) — prerequisite FR-CHAT-014/015. Errors are never treated as abstentions.

**Unanswerable items.** `should_answer = false`. Retrieval metrics with an empty relevant set are excluded from their averages and covered by MET-R-011; generation is scored by MET-G-008 (and hallucination if facts are asserted).

**Aggregation and uncertainty.** Item-level scores, macro-averaged per category and overall; 95% bootstrap CIs (≥ 1,000 resamples, seeded); paired bootstrap for baseline-vs-candidate deltas; Wilson intervals for proportions. Sample sizes always reported.

**Reproducibility.** A metric value is reproducible when the run snapshot records: code commit, dataset version + hash, pipeline/strategy config ids, model + prompt versions (including judge), embedding profile, index build id, relevance rule version, random seeds, and price table version (cost metrics).

## Metric index

| ID | Metric | Category | Method | Proposed threshold | Milestone |
|---|---|---|---|---|---|
| [MET-R-001](#met-r-001) | Recall@k | Retrieval | DETERMINISTIC | ≥ 0.80 @5 (proposed) | M4.1 (baseline M3.1) |
| [MET-R-002](#met-r-002) | Precision@k | Retrieval | DETERMINISTIC | ≥ 0.40 @5 (proposed) | M4.1 |
| [MET-R-003](#met-r-003) | Mean Reciprocal Rank (MRR) | Retrieval | DETERMINISTIC | ≥ 0.70 (proposed) | M4.1 |
| [MET-R-004](#met-r-004) | nDCG@k | Retrieval | DETERMINISTIC | ≥ 0.75 @10 (proposed) | M4.1 |
| [MET-R-005](#met-r-005) | Hit Rate@k | Retrieval | DETERMINISTIC | ≥ 0.90 @5 (proposed) | M3.1 |
| [MET-R-006](#met-r-006) | Context relevance | Retrieval / context | HYBRID | ≥ 0.50 (proposed) | M4.2 |
| [MET-R-007](#met-r-007) | Context coverage | Retrieval / context | DETERMINISTIC | ≥ 0.80 (proposed) | M4.1 |
| [MET-R-008](#met-r-008) | Context precision | Retrieval / context | DETERMINISTIC | ≥ 0.60 (proposed) | M4.1 |
| [MET-R-009](#met-r-009) | Context recall | Retrieval / context | MODEL_JUDGED | ≥ 0.75 (proposed) | M4.2 |
| [MET-R-010](#met-r-010) | ANN recall@k vs exact | Retrieval / index | DETERMINISTIC | ≥ 0.95 @10 (proposed) | M7 (tool in M1.1) |
| [MET-R-011](#met-r-011) | False-evidence rate (unanswerable) | Retrieval | DETERMINISTIC | ≤ 0.20 (proposed) | M3.1 |
| [MET-G-001](#met-g-001) | Faithfulness | Generation | MODEL_JUDGED | ≥ 0.90 (proposed) | M4.2 |
| [MET-G-002](#met-g-002) | Hallucination rate | Generation | MODEL_JUDGED | ≤ 0.05 (proposed) | M4.2 |
| [MET-G-003](#met-g-003) | Unsupported claim rate | Generation | MODEL_JUDGED | ≤ 0.10 (proposed) | M4.2 |
| [MET-G-004](#met-g-004) | Answer correctness | Generation | HYBRID | ≥ 0.75 (proposed) | M4.2 |
| [MET-G-005](#met-g-005) | Answer relevance | Generation | MODEL_JUDGED | ≥ 0.80 (proposed) | M4.2 |
| [MET-G-006](#met-g-006) | Answer completeness | Generation | HYBRID | ≥ 0.70 (proposed) | M4.2 |
| [MET-G-007](#met-g-007) | Citation precision | Generation | HYBRID | ≥ 0.90 (proposed) | M4.1 |
| [MET-G-008](#met-g-008) | Abstention accuracy | Generation | DETERMINISTIC | ≥ 0.90 (proposed) | M3.1 |
| [MET-G-009](#met-g-009) | Citation completeness | Generation | MODEL_JUDGED | ≥ 0.80 (proposed) | M4.2 |
| [MET-G-010](#met-g-010) | Noise sensitivity | Generation | HYBRID | ≤ 0.10 drop @0.5 (proposed) | M4.2 |
| [MET-G-011](#met-g-011) | Human evaluation score | Generation | HUMAN | Reported | M5 |
| [MET-G-012](#met-g-012) | Judge calibration agreement | Generation / meta | HUMAN | κ ≥ 0.6 (proposed) | M4.2 |
| [MET-G-013](#met-g-013) | Insufficient-evidence rate | Generation | HYBRID | Report only | M4.2 |
| [MET-K-001](#met-k-001) | Entity precision | Graph | DETERMINISTIC | ≥ 0.85 (proposed) | M11 |
| [MET-K-002](#met-k-002) | Entity recall | Graph | DETERMINISTIC | ≥ 0.80 (proposed) | M11 |
| [MET-K-003](#met-k-003) | Entity F1 | Graph | DETERMINISTIC | ≥ 0.82 (proposed) | M11 |
| [MET-K-004](#met-k-004) | Relationship precision | Graph | DETERMINISTIC | ≥ 0.80 (proposed) | M11 |
| [MET-K-005](#met-k-005) | Relationship recall | Graph | DETERMINISTIC | ≥ 0.70 (proposed) | M11 |
| [MET-K-006](#met-k-006) | Relationship F1 | Graph | DETERMINISTIC | ≥ 0.75 (proposed) | M11 |
| [MET-K-007](#met-k-007) | Entity resolution accuracy | Graph | DETERMINISTIC | ≥ 0.90 (proposed) | M10.2 |
| [MET-K-008](#met-k-008) | Path accuracy | Graph | DETERMINISTIC | ≥ 0.70 (proposed) | M11 |
| [MET-K-009](#met-k-009) | Subgraph precision | Graph | DETERMINISTIC | ≥ 0.60 (proposed) | M11 |
| [MET-K-010](#met-k-010) | Subgraph recall | Graph | DETERMINISTIC | ≥ 0.70 (proposed) | M11 |
| [MET-K-011](#met-k-011) | Multi-hop answer accuracy | Graph | HYBRID | ≥ 0.70 (proposed) | M11 |
| [MET-K-012](#met-k-012) | Graph provenance accuracy | Graph | HYBRID | ≥ 0.95 (proposed) | M11 |
| [MET-K-013](#met-k-013) | Community summary faithfulness | Graph | MODEL_JUDGED | ≥ 0.90 (proposed) | M11 |
| [MET-K-014](#met-k-014) | Graph consistency | Graph | DETERMINISTIC | ≤ 0.01 (proposed) | M10.2 |
| [MET-K-015](#met-k-015) | Temporal accuracy | Graph | HYBRID | ≥ 0.80 (proposed) | M11 |
| [MET-S-001](#met-s-001) | Retrieval latency | System | DETERMINISTIC | NFR-PERF-001 | M3.1 |
| [MET-S-002](#met-s-002) | Generation latency | System | DETERMINISTIC | NFR-PERF-002 | M3.1 |
| [MET-S-003](#met-s-003) | End-to-end latency | System | DETERMINISTIC | NFR-PERF-002 | M3.1 |
| [MET-S-004](#met-s-004) | Time to first token | System | DETERMINISTIC | NFR-PERF-002 | M3.1 |
| [MET-S-005](#met-s-005) | Throughput | System | DETERMINISTIC | Calibrate | M3.1 |
| [MET-S-006](#met-s-006) | Retrieval diversity | System / retrieval | DETERMINISTIC | Report only | M4.2 |
| [MET-S-007](#met-s-007) | Semantic redundancy | System / retrieval | DETERMINISTIC | ≤ 0.10 (proposed) | M4.2 |
| [MET-S-008](#met-s-008) | Retrieval stability | System | DETERMINISTIC | 1.0 for exact search; ≥ 0.95 ANN (proposed) | M4.2 |
| [MET-S-009](#met-s-009) | Answer stability | System | HYBRID | ≥ 0.90 (proposed) | M4.2 |
| [MET-S-010](#met-s-010) | Paraphrase robustness | System | HYBRID | ≥ 0.80 (proposed) | M5 |
| [MET-S-011](#met-s-011) | Error rate by class | System | DETERMINISTIC | ≤ 1% non-client errors (proposed) | M3.1 |
| [MET-S-012](#met-s-012) | Cache hit rate | System | DETERMINISTIC | Report only | M7 |
| [MET-S-013](#met-s-013) | Token consumption | System | DETERMINISTIC | Budget per request (NFR-COST-001) | M3.1 |
| [MET-S-014](#met-s-014) | Cost per query | System | DETERMINISTIC | Budget | M3.1 |
| [MET-S-015](#met-s-015) | Index freshness | System | DETERMINISTIC | ≤ 60 s (proposed) | M7 |
| [MET-S-016](#met-s-016) | Graph freshness | System | DETERMINISTIC | ≤ 1 h (proposed) | M10.2 |
| [MET-S-017](#met-s-017) | Ingestion throughput | System | DETERMINISTIC | NFR-PERF-003 | M3.1 |
| [MET-S-018](#met-s-018) | Resource utilization | System | DETERMINISTIC | NFR-RES-001 | M3.1 |
| [MET-S-019](#met-s-019) | Trace completeness | System | DETERMINISTIC | ≥ 0.99 (proposed) | M3.1 |

Thresholds are **proposals**: none is binding until calibrated against the M3.1/M4 baseline and approved. Machine-readable: [evaluation_metrics.json](evaluation_metrics.json).

## Metric definitions

### MET-R-001

**Recall@k**

- **Category:** Retrieval
- **Definition:** Fraction of relevant evidence units retrieved in the top k.
- **Formula / rubric:** |Rel ∩ Ret@k| / |Rel|
- **Required input data:** Ranked retrieval list (chunk ids + source offsets) per query, k
- **Required reference data:** Validated gold evidence spans (document id, version, start, end) per answerable query
- **Output range / unit:** [0,1]
- **Aggregation:** Macro-average over answerable queries; 95% bootstrap CI
- **Edge cases:** k larger than list → use full list; duplicate hits counted once; span-level relevance via overlap rule (§Definitions)
- **Unanswerable questions:** Excluded from the metric's macro-average (relevant set empty); reported separately via MET-R-011 (false-evidence rate)
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python evaluation service (pure functions; pytest fixtures); Ragas only where noted
- **Validation approach:** Hand-computed fixtures (≥ 10) must match exactly
- **Proposed threshold:** ≥ 0.80 @5 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.1 (baseline M3.1)

### MET-R-002

**Precision@k**

- **Category:** Retrieval
- **Definition:** Fraction of the top k results that are relevant.
- **Formula / rubric:** |Rel ∩ Ret@k| / k
- **Required input data:** Ranked retrieval list (chunk ids + source offsets) per query, k
- **Required reference data:** Validated gold evidence spans (document id, version, start, end) per answerable query
- **Output range / unit:** [0,1]
- **Aggregation:** Macro-average; CI
- **Edge cases:** If fewer than k results returned, denominator stays k (penalizes short lists) — report also Precision@returned
- **Unanswerable questions:** Excluded from the metric's macro-average (relevant set empty); reported separately via MET-R-011 (false-evidence rate)
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python evaluation service (pure functions; pytest fixtures); Ragas only where noted
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.40 @5 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.1

### MET-R-003

**Mean Reciprocal Rank (MRR)**

- **Category:** Retrieval
- **Definition:** Mean of 1/rank of the first relevant result.
- **Formula / rubric:** mean_q 1/rank_q (0 if none in list)
- **Required input data:** Ranked retrieval list (chunk ids + source offsets) per query, k
- **Required reference data:** Validated gold evidence spans (document id, version, start, end) per answerable query
- **Output range / unit:** [0,1]
- **Aggregation:** Mean over answerable queries; CI
- **Edge cases:** Ties broken by stable id order
- **Unanswerable questions:** Excluded from the metric's macro-average (relevant set empty); reported separately via MET-R-011 (false-evidence rate)
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python evaluation service (pure functions; pytest fixtures); Ragas only where noted
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.70 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.1

### MET-R-004

**nDCG@k**

- **Category:** Retrieval
- **Definition:** Discounted cumulative gain normalized by ideal ranking; supports graded relevance (2=primary, 1=supporting).
- **Formula / rubric:** DCG@k = Σ_{i≤k} (2^{g_i}−1)/log2(i+1); nDCG = DCG/IDCG
- **Required input data:** Ranked retrieval list (chunk ids + source offsets) per query, k
- **Required reference data:** Validated gold evidence spans (document id, version, start, end) per answerable query with grades
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** IDCG=0 → item excluded; grades required from annotation
- **Unanswerable questions:** Excluded from the metric's macro-average (relevant set empty); reported separately via MET-R-011 (false-evidence rate)
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python evaluation service (pure functions; pytest fixtures); Ragas only where noted
- **Validation approach:** Fixtures vs reference implementation (e.g. pytrec_eval)
- **Proposed threshold:** ≥ 0.75 @10 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.1

### MET-R-005

**Hit Rate@k**

- **Category:** Retrieval
- **Definition:** Share of queries with at least one relevant result in top k.
- **Formula / rubric:** mean_q 1[|Rel ∩ Ret@k| > 0]
- **Required input data:** Ranked retrieval list (chunk ids + source offsets) per query, k
- **Required reference data:** Validated gold evidence spans (document id, version, start, end) per answerable query
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; Wilson CI
- **Edge cases:** —
- **Unanswerable questions:** Excluded from the metric's macro-average (relevant set empty); reported separately via MET-R-011 (false-evidence rate)
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python evaluation service (pure functions; pytest fixtures); Ragas only where noted
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.90 @5 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M3.1

### MET-R-006

**Context relevance**

- **Category:** Retrieval / context
- **Definition:** Share of context tokens (or chunks) relevant to the question.
- **Formula / rubric:** DET variant: relevant-span tokens in context / context tokens. JUDGE variant: judged-relevant chunks / chunks
- **Required input data:** Final prompt context (after budgeting)
- **Required reference data:** Validated gold evidence spans (document id, version, start, end) per answerable query (DET) or judge rubric v1 (JUDGE)
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** Empty context → undefined, counted under error/abstention metrics
- **Unanswerable questions:** Not computed (no relevant set); context size for unanswerable reported instead
- **Deterministic vs model-judged:** HYBRID
- **Proposed implementation:** Python service; Ragas context_precision as cross-check
- **Validation approach:** DET fixtures; judge calibrated vs ≥ 100 human labels (κ ≥ 0.6 proposed)
- **Proposed threshold:** ≥ 0.50 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-R-007

**Context coverage**

- **Category:** Retrieval / context
- **Definition:** Share of gold evidence spans (by characters) present in the final context.
- **Formula / rubric:** chars(gold ∩ context) / chars(gold)
- **Required input data:** Final context with source offsets
- **Required reference data:** Validated gold evidence spans (document id, version, start, end) per answerable query
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** Partial overlaps count by characters
- **Unanswerable questions:** Excluded from the metric's macro-average (relevant set empty); reported separately via MET-R-011 (false-evidence rate)
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python evaluation service (pure functions; pytest fixtures); Ragas only where noted
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.80 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.1

### MET-R-008

**Context precision**

- **Category:** Retrieval / context
- **Definition:** Rank-aware precision of relevant chunks in the final context (mean of precision@i at relevant positions).
- **Formula / rubric:** Σ_i P@i·rel_i / |Rel ∩ context|
- **Required input data:** Ordered final context
- **Required reference data:** Validated gold evidence spans (document id, version, start, end) per answerable query
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** No relevant chunk in context → 0
- **Unanswerable questions:** Excluded from the metric's macro-average (relevant set empty); reported separately via MET-R-011 (false-evidence rate)
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python service (Ragas context_precision for judged variant)
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.60 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.1

### MET-R-009

**Context recall**

- **Category:** Retrieval / context
- **Definition:** Share of reference-answer key facts attributable to the final context.
- **Formula / rubric:** facts supported by context / reference facts
- **Required input data:** Final context; reference answer key facts
- **Required reference data:** Key-fact list per item (annotated)
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** Facts annotated once per dataset version; judge decides support (calibrated)
- **Unanswerable questions:** Excluded from the metric's macro-average (relevant set empty); reported separately via MET-R-011 (false-evidence rate)
- **Deterministic vs model-judged:** MODEL_JUDGED
- **Proposed implementation:** Python service (Ragas context_recall-compatible rubric)
- **Validation approach:** Judge vs human κ
- **Proposed threshold:** ≥ 0.75 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-R-010

**ANN recall@k vs exact**

- **Category:** Retrieval / index
- **Definition:** Overlap of approximate top-k with exact top-k for the same query vectors.
- **Formula / rubric:** |ANN@k ∩ Exact@k| / k
- **Required input data:** Query vectors; ANN and exact result lists
- **Required reference data:** Exact search output (computed)
- **Output range / unit:** [0,1]
- **Aggregation:** Mean over ≥ 200 queries; CI
- **Edge cases:** Ties at k-th distance counted as match
- **Unanswerable questions:** Computed for all queries (relevance-independent)
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** SQL harness + Python
- **Validation approach:** M0 harness method (c1 log) on synthetic vectors; real corpus in M7
- **Proposed threshold:** ≥ 0.95 @10 (proposed)
- **Baseline calibration:** Per index build; calibrate ef_search
- **Milestone:** M7 (tool in M1.1)

### MET-R-011

**False-evidence rate (unanswerable)**

- **Category:** Retrieval
- **Definition:** Share of unanswerable queries for which retrieval passes the evidence threshold.
- **Formula / rubric:** #unanswerable with ≥1 chunk above threshold / #unanswerable
- **Required input data:** Retrieval list with scores; threshold
- **Required reference data:** should_answer=false labels
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; Wilson CI
- **Edge cases:** Threshold per embedding profile
- **Unanswerable questions:** Defined only on unanswerable items
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python evaluation service (pure functions; pytest fixtures); Ragas only where noted
- **Validation approach:** Fixtures
- **Proposed threshold:** ≤ 0.20 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M3.1

### MET-G-001

**Faithfulness**

- **Category:** Generation
- **Definition:** Share of atomic answer claims entailed by the provided context.
- **Formula / rubric:** supported claims / total claims
- **Required input data:** Answer, final context
- **Required reference data:** None (reference-free)
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI; repeated N runs
- **Edge cases:** 0 claims (abstention) → not scored, counted by MET-G-008; claim extraction model versioned
- **Unanswerable questions:** Abstentions excluded
- **Deterministic vs model-judged:** MODEL_JUDGED
- **Proposed implementation:** Python service; Ragas faithfulness cross-check
- **Validation approach:** Judge vs ≥ 100 human-labelled claims
- **Proposed threshold:** ≥ 0.90 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-G-002

**Hallucination rate**

- **Category:** Generation
- **Definition:** Share of answers containing ≥ 1 claim neither supported by context nor by the reference (fabrication).
- **Formula / rubric:** #answers with fabricated claim / #non-abstained answers
- **Required input data:** Answer, context, reference
- **Required reference data:** Reference answer/facts
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; Wilson CI
- **Edge cases:** Distinguish from insufficient evidence: claim contradicting/absent from context AND reference → hallucination
- **Unanswerable questions:** Answers to unanswerable items that assert facts count as hallucinations
- **Deterministic vs model-judged:** MODEL_JUDGED
- **Proposed implementation:** Python service
- **Validation approach:** Human audit sample 10%
- **Proposed threshold:** ≤ 0.05 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-G-003

**Unsupported claim rate**

- **Category:** Generation
- **Definition:** Share of claims not entailed by context (includes correct-but-ungrounded claims).
- **Formula / rubric:** 1 − Faithfulness at claim level, pooled
- **Required input data:** Answer claims, context
- **Required reference data:** None
- **Output range / unit:** [0,1]
- **Aggregation:** Pooled over claims; CI
- **Edge cases:** Pooled vs per-answer reported
- **Unanswerable questions:** Abstentions excluded
- **Deterministic vs model-judged:** MODEL_JUDGED
- **Proposed implementation:** Python service
- **Validation approach:** As MET-G-001
- **Proposed threshold:** ≤ 0.10 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-G-004

**Answer correctness**

- **Category:** Generation
- **Definition:** Agreement of answer with the reference answer (key facts recall and no contradictions).
- **Formula / rubric:** Key-fact F1 between answer and reference (judge-assisted matching)
- **Required input data:** Answer
- **Required reference data:** Reference answer + key facts
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** Incorrect = contradicts reference; insufficient = omits facts with evidence absent from context (tracked by MET-G-013)
- **Unanswerable questions:** Unanswerable: correct iff abstained (scored in MET-G-008)
- **Deterministic vs model-judged:** HYBRID
- **Proposed implementation:** Python service; existing expected_answer_contains as DET lower bound
- **Validation approach:** Human labels on 100 items
- **Proposed threshold:** ≥ 0.75 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-G-005

**Answer relevance**

- **Category:** Generation
- **Definition:** Degree to which the answer addresses the question.
- **Formula / rubric:** Judge rubric 1–5 normalized to [0,1]
- **Required input data:** Question, answer
- **Required reference data:** Rubric v1
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** Abstention scored separately
- **Unanswerable questions:** Excluded
- **Deterministic vs model-judged:** MODEL_JUDGED
- **Proposed implementation:** Python service; Ragas answer_relevancy cross-check
- **Validation approach:** κ vs human
- **Proposed threshold:** ≥ 0.80 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-G-006

**Answer completeness**

- **Category:** Generation
- **Definition:** Share of reference key facts present in the answer.
- **Formula / rubric:** facts present / reference facts
- **Required input data:** Answer
- **Required reference data:** Key facts
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** —
- **Unanswerable questions:** Excluded
- **Deterministic vs model-judged:** HYBRID
- **Proposed implementation:** Python service
- **Validation approach:** Human labels
- **Proposed threshold:** ≥ 0.70 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-G-007

**Citation precision**

- **Category:** Generation
- **Definition:** Share of citations whose cited span supports the attached claim.
- **Formula / rubric:** supporting citations / total citations
- **Required input data:** Answer citations (span ids), claims
- **Required reference data:** Context spans
- **Output range / unit:** [0,1]
- **Aggregation:** Pooled; CI
- **Edge cases:** Citation to non-existent span = unsupported (DET check)
- **Unanswerable questions:** Abstentions excluded
- **Deterministic vs model-judged:** HYBRID
- **Proposed implementation:** Python service (DET resolution + judged support)
- **Validation approach:** Fixtures + human sample
- **Proposed threshold:** ≥ 0.90 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.1

### MET-G-008

**Abstention accuracy**

- **Category:** Generation
- **Definition:** Correct decisions to answer or abstain.
- **Formula / rubric:** (TP_abstain + TN_answer) / N; also abstention precision/recall
- **Required input data:** Response status (ANSWERED/ABSTAINED/ERROR)
- **Required reference data:** should_answer labels
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; Wilson CI; per category
- **Edge cases:** ERROR responses excluded and reported as error rate (never counted as abstentions)
- **Unanswerable questions:** Core of this metric
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python evaluation service (pure functions; pytest fixtures); Ragas only where noted
- **Validation approach:** Fixtures; relies on FR-CHAT-014/015 status codes
- **Proposed threshold:** ≥ 0.90 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M3.1

### MET-G-009

**Citation completeness**

- **Category:** Generation
- **Definition:** Share of supported claims that carry at least one citation.
- **Formula / rubric:** cited supported claims / supported claims
- **Required input data:** Claims, citations
- **Required reference data:** Context
- **Output range / unit:** [0,1]
- **Aggregation:** Pooled; CI
- **Edge cases:** —
- **Unanswerable questions:** Excluded
- **Deterministic vs model-judged:** MODEL_JUDGED
- **Proposed implementation:** Python service
- **Validation approach:** Human sample
- **Proposed threshold:** ≥ 0.80 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-G-010

**Noise sensitivity**

- **Category:** Generation
- **Definition:** Drop in correctness when irrelevant or contradictory chunks are injected at fixed ratios.
- **Formula / rubric:** Correctness(clean) − Correctness(noisy@r) per noise ratio r
- **Required input data:** Answers under controlled context perturbation
- **Required reference data:** Reference
- **Output range / unit:** [−1,1]
- **Aggregation:** Mean delta; paired CI
- **Edge cases:** Protocol versioned (ratios 0.25/0.5)
- **Unanswerable questions:** Excluded
- **Deterministic vs model-judged:** HYBRID
- **Proposed implementation:** Python service (Ragas noise_sensitivity cross-check)
- **Validation approach:** Protocol fixtures
- **Proposed threshold:** ≤ 0.10 drop @0.5 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-G-011

**Human evaluation score**

- **Category:** Generation
- **Definition:** Rubric-based human ratings (correctness, groundedness, helpfulness).
- **Formula / rubric:** Mean rubric score normalized; κ per batch
- **Required input data:** Answers
- **Required reference data:** Rubric v1
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI; κ
- **Edge cases:** Annotator disagreement adjudicated
- **Unanswerable questions:** Rated for abstention appropriateness
- **Deterministic vs model-judged:** HUMAN
- **Proposed implementation:** Annotation tool (WF-017)
- **Validation approach:** Inter-annotator agreement κ ≥ 0.6 (proposed)
- **Proposed threshold:** Reported
- **Baseline calibration:** Per batch
- **Milestone:** M5

### MET-G-012

**Judge calibration agreement**

- **Category:** Generation / meta
- **Definition:** Agreement between LLM judge and human labels per metric and judge version.
- **Formula / rubric:** Cohen's κ (categorical) or Spearman ρ (ordinal)
- **Required input data:** Judge labels
- **Required reference data:** Human labels
- **Output range / unit:** [−1,1]
- **Aggregation:** Per judge version
- **Edge cases:** Minimum 100 labelled items per metric
- **Unanswerable questions:** Included
- **Deterministic vs model-judged:** HUMAN
- **Proposed implementation:** Python service
- **Validation approach:** Re-run on judge/prompt change
- **Proposed threshold:** κ ≥ 0.6 (proposed)
- **Baseline calibration:** Mandatory before judge metrics gate
- **Milestone:** M4.2

### MET-G-013

**Insufficient-evidence rate**

- **Category:** Generation
- **Definition:** Share of answerable items where the answer is incomplete because required evidence was absent from context.
- **Formula / rubric:** #items with missing facts not present in context / #answerable
- **Required input data:** Answer, context, key facts
- **Required reference data:** Key facts
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** Separates retrieval failure from generation error
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** HYBRID
- **Proposed implementation:** Python service
- **Validation approach:** Human sample
- **Proposed threshold:** Report only
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-K-001

**Entity precision**

- **Category:** Graph
- **Definition:** Share of extracted entities that match gold entities (type + canonical name/alias).
- **Formula / rubric:** |E_pred ∩ E_gold| / |E_pred|
- **Required input data:** Extracted entities
- **Required reference data:** Validated gold entities
- **Output range / unit:** [0,1]
- **Aggregation:** Micro and macro by type; CI
- **Edge cases:** Alias matching via gold alias table
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python service
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.85 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M11

### MET-K-002

**Entity recall**

- **Category:** Graph
- **Definition:** Share of gold entities extracted.
- **Formula / rubric:** |E_pred ∩ E_gold| / |E_gold|
- **Required input data:** Extracted entities
- **Required reference data:** Gold entities
- **Output range / unit:** [0,1]
- **Aggregation:** Micro/macro; CI
- **Edge cases:** —
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python service
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.80 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M11

### MET-K-003

**Entity F1**

- **Category:** Graph
- **Definition:** Harmonic mean of entity precision and recall.
- **Formula / rubric:** 2PR/(P+R)
- **Required input data:** —
- **Required reference data:** —
- **Output range / unit:** [0,1]
- **Aggregation:** Micro/macro
- **Edge cases:** P+R=0 → 0
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python service
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.82 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M11

### MET-K-004

**Relationship precision**

- **Category:** Graph
- **Definition:** Share of extracted (head, type, tail) triples matching gold after entity resolution.
- **Formula / rubric:** |T_pred ∩ T_gold| / |T_pred|
- **Required input data:** Triples
- **Required reference data:** Gold triples
- **Output range / unit:** [0,1]
- **Aggregation:** Micro/macro; CI
- **Edge cases:** Direction-sensitive unless relation declared symmetric
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python service
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.80 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M11

### MET-K-005

**Relationship recall**

- **Category:** Graph
- **Definition:** Share of gold triples extracted.
- **Formula / rubric:** |T_pred ∩ T_gold| / |T_gold|
- **Required input data:** Triples
- **Required reference data:** Gold triples
- **Output range / unit:** [0,1]
- **Aggregation:** Micro/macro; CI
- **Edge cases:** —
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python service
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.70 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M11

### MET-K-006

**Relationship F1**

- **Category:** Graph
- **Definition:** Harmonic mean of relationship P and R.
- **Formula / rubric:** 2PR/(P+R)
- **Required input data:** —
- **Required reference data:** —
- **Output range / unit:** [0,1]
- **Aggregation:** Micro/macro
- **Edge cases:** —
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python service
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.75 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M11

### MET-K-007

**Entity resolution accuracy**

- **Category:** Graph
- **Definition:** Pairwise correctness of merge decisions (B-cubed F1 also reported).
- **Formula / rubric:** correct pair decisions / evaluated pairs
- **Required input data:** Clusters
- **Required reference data:** Gold clusters
- **Output range / unit:** [0,1]
- **Aggregation:** Pairwise + B-cubed
- **Edge cases:** Singletons included
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python service
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.90 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M10.2

### MET-K-008

**Path accuracy**

- **Category:** Graph
- **Definition:** Share of multi-hop questions where the returned reasoning path equals (or is equivalent to) a gold path.
- **Formula / rubric:** #correct paths / #multi-hop items
- **Required input data:** Returned paths
- **Required reference data:** Validated gold paths
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** Equivalent paths defined by ontology rules
- **Unanswerable questions:** Unanswerable multi-hop: correct iff no path returned
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python service
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.70 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M11

### MET-K-009

**Subgraph precision**

- **Category:** Graph
- **Definition:** Share of returned nodes/edges that belong to the gold evidence subgraph.
- **Formula / rubric:** |G_ret ∩ G_gold| / |G_ret|
- **Required input data:** Returned subgraph
- **Required reference data:** Gold subgraph
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** Nodes and edges reported separately
- **Unanswerable questions:** Excluded
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python service
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.60 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M11

### MET-K-010

**Subgraph recall**

- **Category:** Graph
- **Definition:** Share of the gold evidence subgraph returned.
- **Formula / rubric:** |G_ret ∩ G_gold| / |G_gold|
- **Required input data:** Returned subgraph
- **Required reference data:** Gold subgraph
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** —
- **Unanswerable questions:** Excluded
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python service
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.70 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M11

### MET-K-011

**Multi-hop answer accuracy**

- **Category:** Graph
- **Definition:** Correctness of final answers on multi-hop items.
- **Formula / rubric:** As MET-G-004 restricted to multi-hop items
- **Required input data:** Answers
- **Required reference data:** Reference
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** —
- **Unanswerable questions:** Abstention correctness as MET-G-008
- **Deterministic vs model-judged:** HYBRID
- **Proposed implementation:** Python service
- **Validation approach:** Human sample
- **Proposed threshold:** ≥ 0.70 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M11

### MET-K-012

**Graph provenance accuracy**

- **Category:** Graph
- **Definition:** Share of facts used in answers whose provenance spans actually state the fact.
- **Formula / rubric:** supported provenance links / provenance links checked
- **Required input data:** Facts with provenance
- **Required reference data:** Source spans
- **Output range / unit:** [0,1]
- **Aggregation:** Pooled; CI
- **Edge cases:** Sampled audit if large
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** HYBRID
- **Proposed implementation:** Python service
- **Validation approach:** Human audit sample
- **Proposed threshold:** ≥ 0.95 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M11

### MET-K-013

**Community summary faithfulness**

- **Category:** Graph
- **Definition:** Faithfulness of community summaries to member facts/spans.
- **Formula / rubric:** As MET-G-001 with community facts as context
- **Required input data:** Summaries
- **Required reference data:** Community facts
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** —
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** MODEL_JUDGED
- **Proposed implementation:** Python service
- **Validation approach:** Judge calibration
- **Proposed threshold:** ≥ 0.90 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M11

### MET-K-014

**Graph consistency**

- **Category:** Graph
- **Definition:** Rate of constraint violations, orphan nodes and conflicting facts per build.
- **Formula / rubric:** violations / facts (each type reported)
- **Required input data:** Graph snapshot
- **Required reference data:** Ontology constraints
- **Output range / unit:** [0,1]
- **Aggregation:** Per build
- **Edge cases:** Conflicts with temporal validity are not violations
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Cypher checks + Python
- **Validation approach:** Seeded-violation fixtures
- **Proposed threshold:** ≤ 0.01 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M10.2

### MET-K-015

**Temporal accuracy**

- **Category:** Graph
- **Definition:** Correctness of time-qualified answers/facts (validity intervals, ordering).
- **Formula / rubric:** #correct temporal items / #temporal items
- **Required input data:** Answers/facts with time
- **Required reference data:** Gold temporal annotations
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** Granularity rules documented
- **Unanswerable questions:** Excluded
- **Deterministic vs model-judged:** HYBRID
- **Proposed implementation:** Python service
- **Validation approach:** Fixtures
- **Proposed threshold:** ≥ 0.80 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M11

### MET-S-001

**Retrieval latency**

- **Category:** System
- **Definition:** Time from retrieval-stage start to ranked candidates available.
- **Formula / rubric:** Timer per stage
- **Required input data:** Traces
- **Required reference data:** —
- **Output range / unit:** ms
- **Aggregation:** P50/P95/P99 per strategy
- **Edge cases:** Cold vs warm reported separately
- **Unanswerable questions:** Included
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Micrometer timers + OTel
- **Validation approach:** Load test
- **Proposed threshold:** NFR-PERF-001
- **Baseline calibration:** Baseline M3.1
- **Milestone:** M3.1

### MET-S-002

**Generation latency**

- **Category:** System
- **Definition:** Time spent in generation provider calls.
- **Formula / rubric:** Timer
- **Required input data:** Traces
- **Required reference data:** —
- **Output range / unit:** ms
- **Aggregation:** P50/P95/P99 per model
- **Edge cases:** Retries included and counted
- **Unanswerable questions:** Included (0 for deterministic abstention)
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Micrometer + OTel
- **Validation approach:** Load test
- **Proposed threshold:** NFR-PERF-002
- **Baseline calibration:** Baseline M3.1
- **Milestone:** M3.1

### MET-S-003

**End-to-end latency**

- **Category:** System
- **Definition:** Request received → response complete.
- **Formula / rubric:** Timer
- **Required input data:** Traces
- **Required reference data:** —
- **Output range / unit:** ms
- **Aggregation:** P50/P95/P99
- **Edge cases:** —
- **Unanswerable questions:** Included
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Micrometer + OTel
- **Validation approach:** Load test
- **Proposed threshold:** NFR-PERF-002
- **Baseline calibration:** Baseline
- **Milestone:** M3.1

### MET-S-004

**Time to first token**

- **Category:** System
- **Definition:** Request received → first streamed token.
- **Formula / rubric:** Timer
- **Required input data:** SSE traces
- **Required reference data:** —
- **Output range / unit:** ms
- **Aggregation:** P50/P95
- **Edge cases:** Only for streaming endpoint
- **Unanswerable questions:** Abstention: time to abstention payload
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Micrometer + OTel
- **Validation approach:** Load test
- **Proposed threshold:** NFR-PERF-002
- **Baseline calibration:** Baseline
- **Milestone:** M3.1

### MET-S-005

**Throughput**

- **Category:** System
- **Definition:** Completed requests per second at a target error rate.
- **Formula / rubric:** count/time
- **Required input data:** Load-test results
- **Required reference data:** —
- **Output range / unit:** req/s
- **Aggregation:** Max sustainable at error rate < 1%
- **Edge cases:** —
- **Unanswerable questions:** Included
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** k6/Gatling
- **Validation approach:** Repeatable scenario
- **Proposed threshold:** Calibrate
- **Baseline calibration:** Baseline
- **Milestone:** M3.1

### MET-S-006

**Retrieval diversity**

- **Category:** System / retrieval
- **Definition:** Mean pairwise embedding distance among top-k chunks plus distinct-document ratio.
- **Formula / rubric:** 1 − mean cos(c_i,c_j); |docs|/k
- **Required input data:** Top-k chunk embeddings (fixed reference embedding profile)
- **Required reference data:** —
- **Output range / unit:** [0,1]
- **Aggregation:** Mean over queries; CI
- **Edge cases:** Reference profile fixed so values are comparable across experiments
- **Unanswerable questions:** Included
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python evaluation service (pure functions; pytest fixtures); Ragas only where noted
- **Validation approach:** Fixtures
- **Proposed threshold:** Report only
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-S-007

**Semantic redundancy**

- **Category:** System / retrieval
- **Definition:** Share of context chunk pairs above a near-duplicate similarity threshold.
- **Formula / rubric:** #pairs with cos ≥ 0.95 / #pairs
- **Required input data:** Final context embeddings (reference profile)
- **Required reference data:** —
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** Threshold versioned
- **Unanswerable questions:** Included
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python evaluation service (pure functions; pytest fixtures); Ragas only where noted
- **Validation approach:** Fixtures
- **Proposed threshold:** ≤ 0.10 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-S-008

**Retrieval stability**

- **Category:** System
- **Definition:** Overlap of top-k across repeated runs of identical query and configuration.
- **Formula / rubric:** mean Jaccard(Ret_run_i@k, Ret_run_j@k)
- **Required input data:** N ≥ 5 repeated runs
- **Required reference data:** —
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** Deterministic pipelines must score 1.0
- **Unanswerable questions:** Included
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python evaluation service (pure functions; pytest fixtures); Ragas only where noted
- **Validation approach:** Repeated-run protocol
- **Proposed threshold:** 1.0 for exact search; ≥ 0.95 ANN (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-S-009

**Answer stability**

- **Category:** System
- **Definition:** Semantic agreement of answers across repeated runs (temperature as configured).
- **Formula / rubric:** mean pairwise judged equivalence (or embedding similarity with fixed reference profile)
- **Required input data:** N ≥ 5 runs
- **Required reference data:** —
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** Seed/temperature recorded
- **Unanswerable questions:** Abstention consistency counted
- **Deterministic vs model-judged:** HYBRID
- **Proposed implementation:** Python evaluation service (pure functions; pytest fixtures); Ragas only where noted
- **Validation approach:** Repeated-run protocol
- **Proposed threshold:** ≥ 0.90 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M4.2

### MET-S-010

**Paraphrase robustness**

- **Category:** System
- **Definition:** Consistency of retrieval/answers across validated paraphrases of the same question.
- **Formula / rubric:** mean Jaccard of Ret@k across paraphrases; correctness variance
- **Required input data:** Paraphrase groups (FR-SYN-005)
- **Required reference data:** Paraphrase groups
- **Output range / unit:** [0,1]
- **Aggregation:** Mean; CI
- **Edge cases:** Paraphrases validated as equivalent
- **Unanswerable questions:** Included
- **Deterministic vs model-judged:** HYBRID
- **Proposed implementation:** Python evaluation service (pure functions; pytest fixtures); Ragas only where noted
- **Validation approach:** Validated paraphrase set
- **Proposed threshold:** ≥ 0.80 (proposed)
- **Baseline calibration:** Set from M3 baseline (Basic and Enhanced) with bootstrap CI; binding only after human approval
- **Milestone:** M5

### MET-S-011

**Error rate by class**

- **Category:** System
- **Definition:** Share of requests ending in each error class (FR-CHAT-015).
- **Formula / rubric:** #errors_class / #requests
- **Required input data:** Response status/error codes
- **Required reference data:** —
- **Output range / unit:** [0,1]
- **Aggregation:** Per class per window
- **Edge cases:** Abstentions are not errors
- **Unanswerable questions:** Included
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Micrometer counters
- **Validation approach:** Fault injection
- **Proposed threshold:** ≤ 1% non-client errors (proposed)
- **Baseline calibration:** Baseline
- **Milestone:** M3.1

### MET-S-012

**Cache hit rate**

- **Category:** System
- **Definition:** Hits / lookups per cache.
- **Formula / rubric:** hits / (hits+misses)
- **Required input data:** Cache counters
- **Required reference data:** —
- **Output range / unit:** [0,1]
- **Aggregation:** Per cache per window
- **Edge cases:** —
- **Unanswerable questions:** Included
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Micrometer
- **Validation approach:** Unit test
- **Proposed threshold:** Report only
- **Baseline calibration:** —
- **Milestone:** M7

### MET-S-013

**Token consumption**

- **Category:** System
- **Definition:** Input/output tokens per request, by model role.
- **Formula / rubric:** Σ tokens from provider usage fields
- **Required input data:** Provider usage metadata
- **Required reference data:** —
- **Output range / unit:** tokens
- **Aggregation:** Sum/mean/P95
- **Edge cases:** Missing usage → estimated and flagged
- **Unanswerable questions:** Included (0 for deterministic abstention)
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Micrometer + trace attributes
- **Validation approach:** Compare with provider billing sample
- **Proposed threshold:** Budget per request (NFR-COST-001)
- **Baseline calibration:** Baseline
- **Milestone:** M3.1

### MET-S-014

**Cost per query**

- **Category:** System
- **Definition:** Estimated monetary cost per request from tokens × versioned price table.
- **Formula / rubric:** Σ tokens_role × price_role
- **Required input data:** Token metrics; price table version
- **Required reference data:** Price table
- **Output range / unit:** currency
- **Aggregation:** Mean/P95; per strategy
- **Edge cases:** Price table versioned; local models priced at 0 + infra estimate
- **Unanswerable questions:** Included
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Python/Java util
- **Validation approach:** Reconcile with provider invoice sample
- **Proposed threshold:** Budget
- **Baseline calibration:** Baseline
- **Milestone:** M3.1

### MET-S-015

**Index freshness**

- **Category:** System
- **Definition:** Time from document version READY to searchable in the active index.
- **Formula / rubric:** t_searchable − t_ready
- **Required input data:** Ingestion + index events
- **Required reference data:** —
- **Output range / unit:** s
- **Aggregation:** P95
- **Edge cases:** —
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Events + metrics
- **Validation approach:** Integration test
- **Proposed threshold:** ≤ 60 s (proposed)
- **Baseline calibration:** Baseline
- **Milestone:** M7

### MET-S-016

**Graph freshness**

- **Category:** System
- **Definition:** Time from document version READY to facts in the active graph version.
- **Formula / rubric:** t_graph − t_ready
- **Required input data:** Graph build events
- **Required reference data:** —
- **Output range / unit:** s
- **Aggregation:** P95
- **Edge cases:** Batch builds report build lag
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Events + metrics
- **Validation approach:** Integration test
- **Proposed threshold:** ≤ 1 h (proposed)
- **Baseline calibration:** Baseline
- **Milestone:** M10.2

### MET-S-017

**Ingestion throughput**

- **Category:** System
- **Definition:** Chunks (and documents) processed per second; failure rate.
- **Formula / rubric:** chunks / wall-clock s
- **Required input data:** Ingestion job metrics
- **Required reference data:** —
- **Output range / unit:** chunks/s
- **Aggregation:** Per run
- **Edge cases:** Provider mocked vs live reported separately
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Micrometer
- **Validation approach:** Benchmark corpus
- **Proposed threshold:** NFR-PERF-003
- **Baseline calibration:** Baseline
- **Milestone:** M3.1

### MET-S-018

**Resource utilization**

- **Category:** System
- **Definition:** CPU, heap, DB connections, DB CPU/IO during workloads.
- **Formula / rubric:** Sampled gauges
- **Required input data:** JVM/DB metrics
- **Required reference data:** —
- **Output range / unit:** %, MB
- **Aggregation:** P95 during test
- **Edge cases:** —
- **Unanswerable questions:** N/A
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** Micrometer + Prometheus
- **Validation approach:** Load test
- **Proposed threshold:** NFR-RES-001
- **Baseline calibration:** Baseline
- **Milestone:** M3.1

### MET-S-019

**Trace completeness**

- **Category:** System
- **Definition:** Share of requests with a complete trace (all mandatory stages present).
- **Formula / rubric:** complete traces / requests
- **Required input data:** Traces
- **Required reference data:** Stage schema
- **Output range / unit:** [0,1]
- **Aggregation:** Per window
- **Edge cases:** Sampling accounted for
- **Unanswerable questions:** Included
- **Deterministic vs model-judged:** DETERMINISTIC
- **Proposed implementation:** OTel collector query
- **Validation approach:** Test
- **Proposed threshold:** ≥ 0.99 (proposed)
- **Baseline calibration:** —
- **Milestone:** M3.1
