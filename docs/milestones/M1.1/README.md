# M1.1 — Execution Status

M1.1 is the first M1 milestone of the approved roadmap ([IMPLEMENTATION_ROADMAP.md](../../roadmap/IMPLEMENTATION_ROADMAP.md)). The owner approved the detailed M1.1 implementation plan on 2026-12-09. It is executed as four bounded packages. These packages subdivide M1.1; they do not change the roadmap, milestone dependencies, finding allocations or acceptance criteria.

| Package | Scope | Status |
|---|---|---|
| **M1.1-A** | Build, security and test isolation: DEF-001 (preventive), DEF-003, SEC-002, TEST-003, SEC-006a, TEST-004a | **CONDITIONALLY_CLOSED** (package level). PR #12 was merged by the owner as `394e8cf` on 2026-12-09, with the accepted observations REV-A-01..06 (below). See [M1.1-A_IMPLEMENTATION_REVIEW.md](M1.1-A_IMPLEMENTATION_REVIEW.md). |
| **M1.1-B** | Centralised database and migration foundation (ARCH-001, DEF-002 schema part, database-migrations module and its CI) | **Batch 1: CONDITIONALLY_CLOSED** (PR #13 merged by the owner as `e7a1e08`, 2026-12-10). |
| **M1.1-C** | Embedding and retrieval correctness (DEF-002 query part, DEF-004, HD-01) | **Batch 1: CONDITIONALLY_CLOSED** (PR #13, `e7a1e08`). |
| **M1.1-D** | Recovery, legacy protection and acceptance (including AC-M1.1-07) | **Batch 1 (synthetic recovery only): CONDITIONALLY_CLOSED** (PR #13, `e7a1e08`). AC-M1.1-07 (real legacy assessment) is **not started** and needs separate authorisation. |

**Batch 1** (M1.1-B, M1.1-C and synthetic M1.1-D) runs on branch `feature/m1.1-database-retrieval-foundation` as one consolidated PR (#13). The owner merged it manually as `e7a1e08` on 2026-12-10 and recorded Batch 1 as **CONDITIONALLY_CLOSED** after post-merge verification ([M0_HUMAN_REVIEW.md §4.4](../M0/M0_HUMAN_REVIEW.md)); full M1.1 acceptance and AC-M1.1-07 remain outstanding. The next authorised work is M1.3 Batch 2A (SEC-004a), see [docs/milestones/M1.3](../M1.3/README.md). See [M1.1-BATCH1_CONSOLIDATED_REVIEW.md](M1.1-BATCH1_CONSOLIDATED_REVIEW.md). It follows the [Batched Autonomous Delivery Model](BATCHED_AUTONOMOUS_DELIVERY_MODEL.md).

**M1.1-A observations accepted at its merge** (non-primary; they do not change the 49 findings):

| ID | Observation | State |
|---|---|---|
| REV-A-01 | Mandatory required status checks | **Resolved.** `mainprotect` requires the three checks. |
| REV-A-02 | Debug class remains packaged | Accepted |
| REV-A-03 | Native Windows OS-level isolation gap | Accepted |
| REV-A-04 | BOM allow-list tightening | Deferred to DEF-020 (M1.2) |
| REV-A-05 | Egress evidence attribution during integration testing | Addressed in Batch 1: DB-lane probes are attributed separately from unit-lane probes |
| REV-A-06 | Minor stale historical wording | Corrected in Batch 1 ([M1.1-A review §12](M1.1-A_IMPLEMENTATION_REVIEW.md#12-post-merge-record-and-corrections-rev-a-06)) |

**Starting baseline of M1.1:** `main` @ `1187851884546f312e4712574e4be4e9be4c3f6f` (tree `8078198588237f6910ad5474fba4dbe7b2be06f4`). Batch 1 starts from `main` @ `394e8cf` (the M1.1-A merge). Outside `docs/`, it is identical to the accepted implementation baseline `1d368d2`. M0/M0.1 are CONDITIONALLY_CLOSED, and the final gate-5 acknowledgment is recorded in [M0_HUMAN_REVIEW.md §4.3](../M0/M0_HUMAN_REVIEW.md).

**M1.1 is not accepted or closed.** Findings stay open until independent review and owner acceptance at the M1.1 gate. The split obligations SEC-006a and TEST-004a do not close SEC-006 or TEST-004, whose primary milestone remains M1.4. The registers in `docs/assessment` and `docs/roadmap` are intentionally unchanged by M1.1-A and Batch 1; statuses change only at the owner's gate.

## Contents

- [M1.1-A_IMPLEMENTATION_REVIEW.md](M1.1-A_IMPLEMENTATION_REVIEW.md): scope, changes, verification, acceptance mapping, limitations, rollback and review focus.
- [evidence/m1.1-a/](evidence/m1.1-a/): selected sanitised verification extracts.
- [M1.1-BATCH1_CONSOLIDATED_REVIEW.md](M1.1-BATCH1_CONSOLIDATED_REVIEW.md) and [evidence/batch1/](evidence/batch1/): Batch 1 (M1.1-B, M1.1-C, synthetic M1.1-D).
- [BATCHED_AUTONOMOUS_DELIVERY_MODEL.md](BATCHED_AUTONOMOUS_DELIVERY_MODEL.md): governance of batched delivery.
- Database documentation: [docs/database/README.md](../../database/README.md), [RECOVERY_RUNBOOK.md](../../database/RECOVERY_RUNBOOK.md), [ADR-0001](../../architecture/decisions/ADR-0001-central-migrations-and-two-stage-retrieval.md).
