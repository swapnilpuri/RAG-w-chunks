# M0 — Discovery, Existing Implementation Assessment & Requirements Specification

**Status:** M0/M0.1 conditionally accepted 2026-12-09 ([M0_HUMAN_REVIEW.md](M0_HUMAN_REVIEW.md) §4). Approved decisions applied in baseline step 1 ([M0_RECONCILIATION_REPORT.md §13](M0_RECONCILIATION_REPORT.md#13-post-acceptance-reconciliation-baseline-step-1)). Baseline PR #9 independently reviewed and **merged** by the owner as `1d368d2` (identical tree to the approved head `a7b9475`). Post-merge verification is recorded in [§14](M0_RECONCILIATION_REPORT.md#14-post-merge-verification-and-documentation-publication). This package was published through documentation PR #10, reviewed and merged by the owner as `10da7e9` ([§15](M0_RECONCILIATION_REPORT.md#15-documentation-merge-verification-and-conditional-closure)). **M0/M0.1: CONDITIONALLY_CLOSED.** All five gates are done: the closure record PR #11 was reviewed at `afe57f2` and merged as `1187851`, and the owner's final gate-5 acknowledgment is recorded in [M0_HUMAN_REVIEW.md §4.3](M0_HUMAN_REVIEW.md). **M1.1 starting baseline: `main` @ `1187851`** (tree `8078198`; source identical to the verified `1d368d2`). M1.1 is authorised and executed in packages; see [docs/milestones/M1.1](../M1.1/README.md). *(Previously recorded here: "Gates 1–4 are done; only the owner's final closure record remains. M1 baseline: `main` @ `10da7e9`. M1 has not started.")*

> Many documents in this package still carry their original M0 header "PROPOSED, pending human review". That header records their status when written. The current status is the conditional acceptance in M0_HUMAN_REVIEW §4: approved decisions are listed in §4.1, and everything else stays a proposal until its gate.

*Original status:* READY_FOR_HUMAN_REVIEW_WITH_LIMITATIONS (2026-12-09). Not accepted until recorded in [M0_HUMAN_REVIEW.md](M0_HUMAN_REVIEW.md).

## Start here

| Document | Purpose |
|---|---|
| [M0_RECONCILIATION_REPORT.md](M0_RECONCILIATION_REPORT.md) | **M0.1** — baseline reconciliation, corrections, consolidated decisions (read first) |
| [M0_ASSESSMENT_REPORT.md](M0_ASSESSMENT_REPORT.md) | Summary of everything below |
| [M0_HUMAN_REVIEW.md](M0_HUMAN_REVIEW.md) | Decisions HD-01..HD-17 and the review record |
| [M0_ACCEPTANCE_CHECKLIST.md](M0_ACCEPTANCE_CHECKLIST.md) | M0 criteria with PASS/PARTIAL/BLOCKED |
| [M1_CORRECTIVE_IMPLEMENTATION_PLAN.md](M1_CORRECTIVE_IMPLEMENTATION_PLAN.md) | Proposed M1.1–M1.4 (not started) |
| [evidence/](evidence/README.md) | Logs, harness sources, scripts |

## Full package

| Folder | Documents |
|---|---|
| [docs/project](../../project/) | PROJECT_VISION, PROJECT_SCOPE, GLOSSARY |
| [docs/requirements](../../requirements/) | FUNCTIONAL_REQUIREMENTS, NON_FUNCTIONAL_REQUIREMENTS, CAPABILITY_REGISTER, REQUIREMENTS_TRACEABILITY_MATRIX, EVALUATION_METRIC_CATALOG (+ JSON/CSV) |
| [docs/architecture](../../architecture/) | AS_IS_ARCHITECTURE, PROPOSED_TARGET_ARCHITECTURE, TECHNOLOGY_ASSESSMENT, diagrams/01–10 (.puml) |
| [docs/assessment](../../assessment/) | REPOSITORY_INVENTORY, EXISTING_CAPABILITY_ASSESSMENT, BUILD_AND_TEST_BASELINE, FINDINGS_REGISTER (+ JSON/CSV), SECURITY_ASSESSMENT, TECHNICAL_DEBT_REGISTER, GAP_ANALYSIS, RISK_REGISTER |
| [docs/design](../../design/) | UI_CAPABILITY_INVENTORY, PROPOSED_WIREFRAME_REGISTER (+ JSON) |
| [docs/roadmap](../../roadmap/) | IMPLEMENTATION_ROADMAP, MILESTONE_DEPENDENCY_MATRIX, MILESTONE_ACCEPTANCE_MATRIX (+ JSON) |

## Regenerating the registers

The tables in FINDINGS_REGISTER, FUNCTIONAL/NON_FUNCTIONAL_REQUIREMENTS, CAPABILITY_REGISTER, EVALUATION_METRIC_CATALOG, the roadmap matrices, the traceability matrix and the wireframe register were generated from one data set with cross-reference checks. The generator was kept outside the repository during M0; edit the JSON/CSV files directly or ask for the generator to be added under `tools/` in a later milestone.

## Rendering diagrams

```bash
java -jar plantuml.jar -tsvg docs/architecture/diagrams/*.puml
```
Diagrams 01–04 are titled **EXISTING**; 05–10 are titled **PROPOSED**.
