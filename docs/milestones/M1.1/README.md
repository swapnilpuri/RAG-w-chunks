# M1.1 — Execution Status

M1.1 is the first M1 milestone of the approved roadmap ([IMPLEMENTATION_ROADMAP.md](../../roadmap/IMPLEMENTATION_ROADMAP.md)). The owner approved the detailed M1.1 implementation plan on 2026-12-09. It is executed as four bounded packages. These packages subdivide M1.1; they do not change the roadmap, milestone dependencies, finding allocations or acceptance criteria.

| Package | Scope | Status |
|---|---|---|
| **M1.1-A** | Build, security and test isolation: DEF-001 (preventive), DEF-003, SEC-002, TEST-003, SEC-006a, TEST-004a | **Implemented, draft PR, awaiting independent review.** See [M1.1-A_IMPLEMENTATION_REVIEW.md](M1.1-A_IMPLEMENTATION_REVIEW.md) |
| M1.1-B | Centralised database and migration foundation (ARCH-001, DEF-002 schema part, database-migrations module and its CI) | Not started, needs separate authorisation |
| M1.1-C | Embedding and retrieval correctness (DEF-002 query part, DEF-004, HD-01) | Not started |
| M1.1-D | Recovery, legacy protection and acceptance (including AC-M1.1-07) | Not started |

**Starting baseline:** `main` @ `1187851884546f312e4712574e4be4e9be4c3f6f` (tree `8078198588237f6910ad5474fba4dbe7b2be06f4`). Outside `docs/`, it is identical to the accepted implementation baseline `1d368d2`. M0/M0.1 are CONDITIONALLY_CLOSED, and the final gate-5 acknowledgment is recorded in [M0_HUMAN_REVIEW.md §4.3](../M0/M0_HUMAN_REVIEW.md).

**M1.1 is not accepted or closed.** Findings stay open until independent review and owner acceptance at the M1.1 gate. The split obligations SEC-006a and TEST-004a do not close SEC-006 or TEST-004, whose primary milestone remains M1.4. The registers in `docs/assessment` and `docs/roadmap` are intentionally unchanged in this package.

## Contents

- [M1.1-A_IMPLEMENTATION_REVIEW.md](M1.1-A_IMPLEMENTATION_REVIEW.md): scope, changes, verification, acceptance mapping, limitations, rollback and review focus.
- [evidence/m1.1-a/](evidence/m1.1-a/): selected sanitised verification extracts.
