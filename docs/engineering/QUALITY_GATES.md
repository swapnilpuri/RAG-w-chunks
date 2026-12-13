# Quality gates

Status: M2 deliverable (AC-M2-02). It maps every mandatory gate to its enforcement point.

## Required checks (ruleset `mainprotect` 9185384; never renamed, never bypassed)

| Required check | Gates inside it |
|---|---|
| Hygiene (BOM and configuration checks) | BOM check and self-test; dataset schema validation and self-test; configuration hardening; workflows reference no secrets; **documentation reference check** (`tools/check_doc_refs.py`: every relative link in `AGENTS.md`, `CLAUDE.md`, `docs/engineering` and `docs/architecture/decisions` resolves, with a seeded broken-link self-test) |
| Build and test (JDK 21, root reactor) | Secret scan; dependency-target and duplicate-class Enforcer self-test; Maven advisory gate; offline hermetic unit lane with test evidence for every module including `rag-core` (zero skipped, egress guard); npm advisory gate; frontend build, unit specs, E2E and axe; disposable DB lane with required suites (every integration suite of the three database modules, listed in the workflow); Compose smoke; README smoke; workspace cleanliness |
| Enforcer rejects unsupported JDK (JDK 25) | The build must fail in Enforcer before compilation |

New lanes run **as steps of a required job**, never as a separate job reached through a bare `needs:` (a skipped required job reports success).

## Merge gates (DR-GOV-02)

G1 (after M1.4), **G2 (after M3.2)**, G3 (after M6.3), G5 (after M12) and G7 (after M19 readiness). Each needs:
1. independent review;
2. corrections;
3. green exact-head CI;
4. owner acceptance;
5. the owner's manual merge;
6. post-merge verification.

G4 and G6 are internal checkpoints.

## Owner decision gates

These block only the work that depends on them. They are listed with their state in `docs/execution/DECISION_REGISTER.md` and `docs/execution/plans/DECISION_GATES_REMAINING.md`.
