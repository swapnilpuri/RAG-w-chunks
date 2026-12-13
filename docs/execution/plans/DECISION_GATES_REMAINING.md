# Remaining evidence-dependent decision gates (v0.5)

These are owner decisions that the activation reconciliation leaves open. None of them is approved. Each one blocks only the work that depends on it. None is deferred to a later merge gate.

## A. Activation limitation — RESOLVED 2026-12-11

| ID | Decision | Evidence / recommendation |
|---|---|---|
| ~~B-WF-PKG~~ **RESOLVED** | Package supplied and verified independently (WIREFRAME_VERIFICATION.md): 28/28 routes, all cross-links resolve, 0 exceptions, 0 external requests, traceability identical to the register and v0.4. Remaining: the register `nav_group`/disposition update (carry-forward). Original text: provide the Wireframes v1.0 package files. | *Historical (earlier on 2026-12-11):* the folder `AdvancedRAGStudio-Wireframes-v1.0/` existed but was **empty**. `AdvancedRAGStudio-Wireframes-v1.0.zip` (named in the v0.4 master prompt) is not present, and it is not in Downloads, Documents, Desktop, Drive or artifacts. Identifiers, mappings and allocations are verified; screen content and navigation links are not. **Unblock:** copy the package into that folder, then re-run the wireframe check only. |

## B. Before G1 (decisions during M1.4)

| ID | Decision | Options | Recommended |
|---|---|---|---|
| **DR-TAR-01** — **APPROVED 2026-12-11** (bounded; AC-M1.4-03 stays OPEN; does not permit M2); **RETIRED 2026-12-12** on `main` (PR #18) after the verified Angular 22 remediation; AC-M1.4-03 **SATISFIED** | `tar` High advisories with no compatible fix on Angular 20 | (a) narrowly scoped exception (TAR_REMEDIATION_ASSESSMENT.md §5) / (b) AC-M1.4-03 stays OPEN until the M2 migration / (c) bring Angular 22 forward into M1.4 | (a), with (b) as the fallback |
| **DR-M2-ELIG** — **APPROVED_CONDITION_SATISFIED 2026-12-12** (PR #18 merged and post-merge verified; general M2 AUTHORIZED_TO_PROCEED — DECISION_REGISTER §H) | M2 dependency eligibility with AC-M1.4-03, AC-M1.1-07, AC-M1 OPEN | grant / withhold until remediation | Owner decision; no M2 dependency exception exists |
| **DR-NG-RESEQ** — **APPROVED 2026-12-11**; DR-NG-MIG targets approved 2026-12-12; **CLOSED 2026-12-12** (merged as PR #18, post-merge verified; DECISION_REGISTER §H) | Bounded Angular remediation before other M2 work, to close AC-M1.4-03 by verified remediation | approve with DR-NG-MIG targets / keep within M2 as planned | Not started |
| **DR-BUDGET-01** — **DECIDED 2026-12-11**: interim single-instance budgets accepted; durable and distributed budgets allocated to M3.1 | Process-local daily budgets (restart, multiple instances) | accept with a single-instance constraint, durable later (M3.1/M18) / durable counters now (needs a migration) | See G1_CORRECTIONS.md §4 |
| **DR-KB-PROV** — **CONFIRMED 2026-12-11**: synthetic provenance and redistribution rights; files stay tracked | Provenance of `AppF_CreditRiskAssessment.docx`, `Applications.xlsx` | confirm rights / untrack (HD-03 method) | See G1_CORRECTIONS.md §6.8 |
| **DR-DEPGRAPH-01** — pin approved and merged in PR #16; post-merge run 48924124188 failed on wrapper discovery (REV-B2A-06 OPEN; correction in `docs/milestones/M1.4/POST_MERGE_REV-B2A-06.md`). **REV-B2A-06 CLOSED 2026-12-12** (run 48936343796 attempt 2; G1 CONDITIONALLY_CLOSED) | REV-B2A-06: change the action pin to v6.0.1 `a64327a7…` (a workflow file change made in M1.4; no permission or setting change) | approve the pin change / keep it failing | Approve |
| **DR-REV-A-02** (*2026-12-12: runtime exclusion preserved as approved architecture per the owner's Wave 2 instruction §11; REV-A-02 not closed*) | DebugController: runtime exclusion (current) vs physical removal | accept runtime exclusion / remove the class | Remove the class (smallest change; closes the finding text) |
| OWNER-ACTION-DEPENDABOT | Enable Dependabot alerts (approved for the owner to execute) | – | Verified still **disabled** on 2026-12-11 |
| **G1-REG** (*OPEN, carried forward 2026-12-12; registers unchanged*) | M1-family register status updates at G1 | per AC_EVIDENCE_RECONCILIATION_M1.csv | Update only criteria with traced evidence. 14 need an explicit trace by ID; 3 have partial gaps. |

## C. Later gates (carried from v0.4 and the milestone register; the M2–M3.2 decisions are consolidated in docs/milestones/G2/G2_DECISION_PACKAGE.md)

| Milestone | Gate | Notes |
|---|---|---|
| M2 | Human architecture approval; **Angular 20→21→22 exact targets** (DR-NG-MIG — *approved and implemented 2026-12-12, see DECISION_REGISTER §G*) | Facts gathered 2026-12-11: v21-lts 21.2.27 (CLI 21.2.33 still pins pacote 21.5.1, so tar remains); latest 22.3.3 / CLI 22.3.1 (no tar; TypeScript 6.0 required; Node ^22.22.3 or ^24.15.0, above the local 24.13.1; vitest support, karma still a peer). Migrate before substantial production UI work. |
| M3.1 | Baseline-0 approval (DR-BL-0); HD-14 tracing | First wireframe-dependent milestone (WF-012, WF-014, WF-015) |
| M3.2 | HD-11b identity provider | – |
| M4.1 / M4.2 | Evaluation thresholds; judge-model use under the approved bounded local inference | One request at a time, 120 s maximum, no downloads without approval |
| M5 | Golden and holdout dataset approval | – |
| M6.1 | HD-12 storage | – |
| M7 | Re-embedding cost authorization | No paid calls; synthetic only unless authorized |
| M8 | HD-10: genuine BM25 vs PostgreSQL FTS | FR-RET-005 is not waived |
| M10.1 | HD-17 graph-store ADR approved **before** implementation | – |
| M15 / M16 | Lifecycle only; M16 depends on the verified M15 lifecycle portion | Approved |
| M18 | Compose plus disposable kind/Helm | Approved |
| M19 | Readiness only; UAT, staging canary and go-live criteria stay OPEN | Approved scope; criteria not waived |
| post-M19 | FR-RET-019 / AC-FR-RET-019 | Retained as deferred |
| Any | AC-M1.1-07 legacy assessment | Stays OPEN; no protected access |

## D. Section C external verifications (not satisfiable by mocks; unchanged)

- Live end-to-end answer.
- Real embedding norms and DEF-017 calibration.
- Real-corpus ANN recall.
- Judge calibration against human labels.
- Human golden-set annotation.
- Actual fine-tuning.
- Pen test.
- Restore drill.
- Staging canary.
- UAT sign-off.
