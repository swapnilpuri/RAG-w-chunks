# Batched Autonomous Delivery Model (governance)

This model has applied since M1.1 Batch 1, authorised by the owner on 2026-12-09. It describes how an authorised batch of packages is delivered without an approval request between packages, while keeping the gates that matter: independent review, human merge and milestone acceptance.

## 1. What a batch authorisation allows

- A named, ordered list of packages (Batch 1: M1.1-B, M1.1-C, synthetic M1.1-D) on **one** branch, delivered as **one consolidated draft PR**.
- The agent plans, implements, tests, fixes, commits and pushes each package in order. It moves to the next package without asking when the internal checkpoint passes (§2).
- Nothing outside the named scope. Unlisted work, the next milestone, and real legacy data are never implied by a batch.

## 2. Internal checkpoint, per package

A package is complete only when all of these hold. Otherwise the agent fixes the problem or escalates (§3).

1. The hermetic root reactor on JDK 21 passes, with real test counts and zero skipped. The accepted suites are unchanged: demorag 45 and ingestion 46, including the 10 DEF-012 DOCX tests.
2. Every new database behaviour is covered by integration tests in the disposable lane. Suites never report zero tests or skips; the lane and the evidence step both fail closed.
3. Security controls from earlier packages are intact (M1.1-A controls, REV-A-01..06).
4. CI on the pushed head is green for the three required jobs, with their exact names.
5. No failing test is committed, no assertion is weakened, and no test is removed.

## 3. Escalation (stop and ask the owner)

- an architectural change or scope expansion;
- an acceptance condition that cannot be met;
- any weakened security control;
- risk to existing data, or any real legacy access;
- a paid provider call;
- an unauthorised destructive operation;
- an unresolvable conflict with the baseline.

A limitation that does not trigger escalation is recorded in the consolidated review and the handoff, not hidden.

## 4. Gates that a batch never replaces

| Gate | Who |
|---|---|
| Independent review of the consolidated PR | Independent reviewer |
| Merge to `main` (ruleset `mainprotect`: PR, required checks, no force-push) | Owner, manually. The agent never merges. |
| Finding closure, AC status changes in the JSON registers, milestone acceptance or closure | Owner, at the milestone gate |
| Anything that touches the protected legacy volume (for example AC-M1.1-07) | Separate, explicit owner authorisation |

The JSON registers (`docs/assessment/findings.json`, `docs/roadmap/acceptance_criteria.json`, `milestones.json`) stay the source of truth. A batch does not change their statuses. Traceability is reported in the consolidated review instead.

## 5. Statuses used

- `READY_FOR_CONSOLIDATED_INDEPENDENT_REVIEW_WITH_LIMITATIONS`: the batch is complete, with evidence; known limitations are listed; nothing is accepted.
- `CONDITIONALLY_CLOSED` (package level): the owner merged the package and recorded it with accepted observations. Example: M1.1-A, with REV-A-01..06. The milestone stays open.
- A package or milestone is **accepted** or **closed** only by an owner statement. An agent never writes this status for its own work.

## 6. Handoff

Each batch ends with a draft PR and a handoff in sections A–I:
- A: status;
- B: branch, head and PR;
- C: what was delivered, by package;
- D: verification and test counts;
- E: CI runs;
- F: acceptance traceability;
- G: security and legacy-data attestation;
- H: limitations and deviations;
- I: what the owner or reviewer must do next.

After the handoff the agent stops. It does not start the next milestone.
