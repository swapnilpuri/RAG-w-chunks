# M2 milestone record: architecture, standards and security design

- **Status:** DELIVERED_IN_G2_DRAFT_PR, proposed for owner acceptance at G2. Nothing here is accepted until the owner decides.
- **Branch / PR:** `feature/g2-m2-m3-measurable-identity`, draft PR #19, base `main` @ `3f6de09` (DECISION_REGISTER §H).
- **Authority:** general M2 AUTHORIZED_TO_PROCEED (owner, 2026-12-12, §H.2). Mandatory approvals preserved.
- **Evidence index:** [G2_HANDOFF.md](../G2/G2_HANDOFF.md) (delivered work, verification log), [G2_DECISION_PACKAGE.md](../G2/G2_DECISION_PACKAGE.md) (decisions requested).

## Acceptance criteria (proposed; the owner decides at G2)

| Criterion | Text | Proposed status | Evidence |
|---|---|---|---|
| AC-M2-01 | ADRs approved for listed decisions | PENDING_OWNER_APPROVAL | ADR-0003 … ADR-0011 in `docs/architecture/decisions/`, each with "As implemented" notes where M3 code exists. Amendment for review: ADR-0005 §6 (`content_key BIGINT`, finding G2-F-01). |
| AC-M2-02 | Standards documents merged and referenced | EVIDENCE_IN_PR | `docs/engineering/` (standards, testing, quality gates, definition of done, migration conventions, security architecture, threat model), `AGENTS.md`, `CLAUDE.md`, ADR template; referenced from `Readme.md`. CI's documentation reference check (`tools/check_doc_refs.py`, self-tested) keeps the links valid. Closes DOC-002 on merge. |
| AC-M2-03 | Threat model reviewed | PENDING_OWNER_REVIEW | `THREAT_MODEL.md`, `SECURITY_ARCHITECTURE.md`. Tested controls: `AuthorizationProbingIT`, `TraceAccessIT`, `RegistryGrantsIT`, `AdminAuthorizationTest`, `AdminAuditIT`, `StudioApiTest` (CORS). HD-11b controls stay open (residual risk R-1). |

## Findings

- **DOC-002:** addressed (see AC-M2-02).
- **DOC-003:** PARTIAL. Authoritative diagrams are kept under `docs/architecture/diagrams/`; rendering them in CI needs an approved PlantUML or Mermaid CLI target (DR-G2-QA).
- NFR-MNT-001 and NFR-TST-002 stay PARTIAL until DR-G2-QA approves the static analysis and coverage tools.

## Not changed by this milestone

AC-M1.1-07 OPEN_NOT_AUTHORIZED; AC-M1 OPEN; G1 CONDITIONALLY_CLOSED; G1-REG and every carry-forward obligation (§H.3). The roadmap register (`docs/roadmap/acceptance_criteria.json`) is updated only after the owner's G2 decision.
