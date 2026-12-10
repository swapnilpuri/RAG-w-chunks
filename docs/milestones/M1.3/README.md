# M1.3 — Execution Status

M1.3 (retrieval, context and error-handling correctness) is planned together with M1.2 as **Batch 2**. The owner approved this planning on 2026-12-10, with the revised Batch 2A / 2B sequencing: the framework prerequisite (SEC-004a) is delivered, reviewed and merged first (AC-M1.3-08), and the rest follows only under separate authorisation.

| Package | Scope | Status |
|---|---|---|
| **Batch 2A** | SEC-004a only: Spring Boot 4.1.3, Spring AI 2.0.3, Camel 4.22.3 LTS (EXC-SEC-004a-01, HD-08a) and the necessary compatibility changes | **Implemented; dedicated draft PR; independent review corrections REV-B2A-01..06 applied; `READY_FOR_FOCUSED_INDEPENDENT_REVERIFICATION`.** See [M1.3-BATCH2A-SEC004A-IMPLEMENTATION.md](M1.3-BATCH2A-SEC004A-IMPLEMENTATION.md) (§11) and [evidence/batch2a/](evidence/batch2a/). |
| **Batch 2B** | M1.2 (DEF-005..DEF-012, DEF-020, TEST-002; AC-M1.2-01..07) and the rest of M1.3 (DEF-013..DEF-019, DEF-021, PERF-002, PERF-004, SEC-009; AC-M1.3-01..07) | **Not authorised. Not started.** |

**Decisions recorded for Batch 2** ([M0_HUMAN_REVIEW.md §4.4](../M0/M0_HUMAN_REVIEW.md)): the bounded M1.1 dependency exception (fresh, disposable and synthetic databases only; AC-M1.1-07 remains outstanding), HD-05 (duplicates), HD-06 (errors and API), HD-08a / EXC-SEC-004a-01 (framework targets), HD-16 (synthetic and mocked provider verification only). HD-05 and HD-06 are implemented in Batch 2B, not in 2A.

**M1.3 is not accepted or closed.** AC-M1.3-08 needs independent review, owner acceptance and the owner's manual merge of Batch 2A, followed by post-merge verification. The registers in `docs/assessment` and `docs/roadmap` are unchanged; statuses change only at the owner's gate.
