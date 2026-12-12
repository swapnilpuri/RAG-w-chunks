# Consolidated Decision Register (DRAFT, not yet committed)

Status: prepared on 2026-12-10 during the Batch 2B transition gate. Read-only planning; nothing here is approved.
Source of the dispositions: `docs/milestones/M0/M0_HUMAN_REVIEW.md` §4.1–§4.4. A recommendation in a table is **not** an approval.

## A. Already decided (not to be asked again)

| ID | Disposition |
|---|---|
| HD-01 | halfvec(3072) HNSW candidates + exact cosine rerank; 3072 dims kept |
| HD-02 | Java 21, enforcer `[21,22)` |
| HD-04 | Central Flyway `database-migrations` module, explicit adoption |
| HD-05 | Skip identical content hash; changed content = new record; no backfill; no versioning before M6.1 |
| HD-06 | Typed errors, deterministic abstention, additive v1 contract, sanitised errors |
| HD-07 | Baseline via reviewed PR |
| HD-08a / EXC-SEC-004a-01 | Boot 4.1.3, Spring AI 2.0.3, Camel 4.22.3; exact versions only |
| HD-15 | Revised roadmap (with modifications) |
| HD-16 | Mocked/synthetic provider verification only; no paid calls |
| ND-1, ND-2, ND-3 | BOM removal (2 files); BLOG.md local; legacy volume preserved |

## B. Open decisions: one consolidated approval package

"Can continue?" = whether implementation that does not depend on the decision can proceed.

| ID | Gate | Decision | Options | Recommended | Trade-offs / security / cost | Can continue? |
|---|---|---|---|---|---|---|
| **DR-GOV-01** | Before any post-2B work | Adopt the Full-Project Autonomous Delivery Model in place of per-batch authorisation (the current model says "the next milestone is never implied by a batch") | adopt / adopt with merge gates G1–G7 / keep per-batch | **Adopt with merge gates G1–G7** (below) | Less owner effort; reviewability preserved by the intermediate gates | No |
| **DR-GOV-02** | Same | Intermediate PR/merge boundaries | one PR / G1–G7 | **G1** after M1.4 (M1 acceptance: M2 depends on M1) · **G2** after M3.2 (identity/tenancy) · **G3** after M6.3 (lifecycle, destructive migrations) · **G4** after M9 · **G5** after M12 · **G6** after M17 · **G7** final | One PR for M1.4–M19 would be unreviewable | No |
| **DR-UI-01** | Before any UI package (M1.4 DEF-022 onwards) | **No approved wireframes exist.** `docs/design` holds a PROPOSED register of 28 screens (with MERGE_CANDIDATE/OPTIONAL items undecided). No HTML wireframes exist in the repo, local folders or artifacts | (a) collaborative design phase: interactive wireframes + design system produced and approved per UI group before implementation; (b) agent drafts all 28 now, owner approves in one batch; (c) build without wireframes | **(b)**, phased: the design system + WF-001/012/014/015/018/020 first (M3–M4), the rest one design gate ahead of their milestones. Also decide merges: WF-006→005, 007→024, 011→010, 019→018; WF-008 optional | (c) breaches the master prompt §9; (a)/(b) add design gates but avoid rework | Yes: backend work continues |
| HD-03 | Before M1.4 | Third-party PDFs in `knowledgebase/`; repository publication | keep / remove from tree / remove from tree + history | **Remove from the tracked tree**, keep them locally ignored; history rewrite only if the repo stays public and you want it (needs a force-push to a protected branch: a separate decision) | Licence exposure (SEC-007) | Yes, except SEC-007 |
| HD-08b | Before M1.4 | Remaining dependency remediation (Guava, Commons Compress, POI; ARCH-002 writer incompatibility; npm/Angular advisories) | patch within line / upgrade to the minimum fixed versions / accept with reachability analysis | **Agent proposes exact target versions after current advisory and reachability triage; you approve those exact versions** (consistent with the exact-version rule of EXC-SEC-004a-01) | DOCX/XLSX stay trusted-source-only until fixed | Partially |
| HD-11a | Before M1.4 | Interim API protection | API key + rate limit + daily call budget / none | **Static API key(s) from env, constant-time compare, per-key rate limit, 401/429**, security on by default outside the `local` profile | AC-M1.4-02 | No (M1.4) |
| HD-14 | M3.1 | Tracing backend | OTEL + Jaeger / OTEL + Tempo / Langfuse / OTEL only | **OTEL instrumentation + local Jaeger in compose**; in-app trace store for RAG step traces (WF-025) | Langfuse adds a stack | Yes until M3.1 |
| HD-11b | M3.2 | Identity provider | Keycloak OIDC / Spring Authorization Server / built-in local users | **Keycloak (dev realm in compose)**, matching the M0 recommendation | Adds one container; real OIDC semantics | Yes until M3.2 |
| HD-09 | M4.1 | Evaluation runtime | Java only / Java + Python worker | **Java only** for deterministic metrics; revisit at M4.2 only if a judge library requires Python | Avoids a second language (§10) | Yes until M4.1 |
| **DR-LOCAL-MODEL** | M4.2, M5, M10.1 | HD-16 extension: authorise a local model runtime (for example Ollama) for judging, synthetic generation and entity extraction | doubles only / local models authorised | **Authorise local models (no cost)**, with doubles in CI | Without it M4.2/M5/M10 are verified only against doubles, and their ACs stay EXTERNAL_OUTSTANDING | Yes |
| **DR-BL-0** | M3.1 → M4 | Baseline-0 metric acceptance, evaluation thresholds, golden/holdout approval | owner sets now / agent proposes from Baseline-0, owner approves | **Agent measures and proposes; owner approves the thresholds and the golden/holdout sets at G2/G4** | A real baseline needs real embeddings (HD-16): synthetic Baseline-0 only, unless you authorise a budget | Yes |
| HD-12 | M6.1 | Object storage | local FS / MinIO | **Local FS** behind a storage interface | No new infrastructure | Yes until M6.1 |
| HD-10 | M8 | Sparse retrieval | PostgreSQL FTS (`ts_rank_cd`, not BM25) / BM25 extension (`pg_search`/ParadeDB, `vectorchord-bm25`) / OpenSearch | **PostgreSQL FTS as `sparse-fts`, labelled as not BM25**; BM25 extension evaluated as a separate strategy only if you approve the extension image change | A BM25 extension changes the pinned pgvector image (HD-01/ADR-0001) | Yes until M8 |
| HD-17 | Before M10.1 | Graph store | Apache AGE / Neo4j / relational tables | **ADR spike of AGE vs relational edge tables in PostgreSQL**, Neo4j only if both fail | AGE keeps one database; Neo4j adds infrastructure and a licence review | Yes until M10.1 |
| HD-13 | Before M15 | Fine-tuning go/no-go | go / conditional / no-go | **Conditional (lifecycle, registry and promotion gates built; no actual training)**, plus amend the M16 dependency to "M4 + M15 lifecycle portion" | Real fine-tuning needs paid or GPU resources | Yes until M15 |
| **DR-SCOPE-01** | Now | M0 open question Q4: is M13–M19 still in scope, and does M19 mean deployment readiness only? | full / M13–M17 in scope, M18–M19 readiness only | **M13–M18 in scope; M19 = readiness, release packaging and a UAT plan; no deployment** | Production go-live has no target environment defined | Yes |
| **DR-DEPLOY-TARGET** | M18 | Packaging target | compose only / compose + Helm (local kind) | **Compose + Helm chart validated on a local kind cluster**, with no cloud | Helm adds verification surface | Yes until M18 |
| AC-M1.1-07 | M1 acceptance (G1) | Real legacy-volume assessment | authorise a read-only copy assessment / defer and accept M1 with the AC open | Your call; it needs separate explicit authorisation | Protected data | Yes |

## C. Outstanding external verifications (not satisfiable by mocks)

Live end-to-end answer; real embedding norms (DEF-017 threshold calibration, L1); real-corpus ANN recall; judge calibration against human labels (M4.2); human annotation of the golden set; actual fine-tuning (M15); pen test (AC-M18-01); restore drill RPO/RTO on real infrastructure (AC-M18-02); canary in staging (AC-FR-CE-012, AC-M19-02); UAT sign-off (AC-M19-01).

## D. Reconciliation overlay — 2026-12-11 (DRAFT, not execution authorization)

Original sections preserved as historical snapshots; this overlay distinguishes later approvals and proposed resolutions.

- DR-UI-01: all 28 v1.0 interactive wireframes accepted for now with limitations; retain direct routes.
- HD-03, HD-09, HD-10, HD-11a/b, HD-12, HD-13, HD-14, HD-17: direction approved in consolidated architecture session; exact dependency targets, genuine BM25 implementation, graph ADR and specific execution permissions remain gated. HD-16 remains mocks/synthetic only until separate explicit authorization.
- HD-08b: exact target versions and reachability evidence pending.
- DR-GOV-01/02: propose G1/G2/G3/G5/G7 merge gates; G4/G6 checkpoints, subject to explicit approval and existing mandatory gates.
- DR-LOCAL-MODEL: pending bounded authorization; no inference, downloads or resource commitments assumed.
- DR-BL-0: approve measured baseline/thresholds at their required gates; DR-EVAL-THRESH and DR-DATASET are linked decision aliases, not waivers.
- DR-SCOPE-01 / DR-DEPLOY-TARGET: propose M13–M18 implementation and M19 readiness only; local Compose + Helm/kind, no deployment or cloud.
- AC-M1.1-07: OPEN; no legacy access. Existing exception only covers Batch 2. Explicit bounded extension needed for later engineering, without full M1 closure.
- FR-RET-019 and AC-FR-RET-019: post-M19, retained in manifest deferred scope.
- M4 umbrella allocation FR-CHAT-010 / AC-FR-CHAT-010: proposed assignment to WP-M4.1, no duplication.
- Master execution prompt received; v0.3 overlay prepared for owner approval. Execution remains unauthorized.

## Approval overlay — 2026-12-11

Owner approved Section 2 of final readiness proposal: DR-GOV-01/02 (G1/G2/G3/G5/G7; G4/G6 internal subject to mandatory gates), bounded local inference (one request at a time, 120 s maximum, existing models preferred, bounded context/output, no unapproved downloads, external calls or training; record model and hardware limits first), extended AC-M1.1-07 dependency exception on disposable databases only (criterion OPEN), M1.4–M18 plus M19 readiness, local Compose/Helm, HD-13 lifecycle only, M16 dependency on verified M15 lifecycle subject to other prerequisites, FR-CHAT-010 execution allocation to M4.1 preserving authoritative M4 mapping. No implementation authorization. Historical text below/above is superseded only where expressly approved. All acceptance criteria and carry-forwards remain binding. HD-08b final targets remain open; see HD-08B_READINESS.md. No protected data, paid calls, deployment, GitHub mutation or production changes. G1 must independently review and obtain owner acceptance and manual merge; no full M1 closure if criteria remain open. Evidence-dependent gates remain mandatory.


## E. Owner approvals recorded on 2026-12-11 (activation reconciliation, v0.5)

Recorded from the owner's final focused activation instruction. **Planning and technical approvals only. Production implementation is NOT authorized.** Sections A–D above are preserved verbatim as history. Where they conflict, this section controls only for the items it names.

### E.1 Approved (do not ask again)

| ID | Disposition |
|---|---|
| ARCH-CONS | Consolidated product architecture |
| DR-UI-01 | Wireframes v1.0, WF-001..WF-028, with documented limitations. Package supplied and verified on 2026-12-11 (WIREFRAME_VERIFICATION.md). |
| DR-GOV-01 | Full-Project Autonomous Engineering |
| DR-GOV-02 | Mandatory merge gates **G1** (after M1.4), **G2** (after M3.2), **G3** (after M6.3), **G5** (after M12), **G7** (after M19 readiness). G4 and G6 are internal checkpoints. |
| DR-LOCAL-MODEL | Bounded local-model inference on synthetic data (limits as in the 2026-12-11 approval overlay) |
| AC-M1.1-07 | Extended dependency exception, disposable databases only. **The criterion remains OPEN.** Protected legacy database or volume access stays prohibited. |
| HD-13 | M15 lifecycle-only scope, no actual fine-tuning |
| M16 dependency | Depends on the verified M15 lifecycle portion, subject to the remaining prerequisites |
| DR-SCOPE-01 | M19 = deployment readiness only |
| DR-DEPLOY-TARGET | Docker Compose plus disposable local Kubernetes/Helm verification |
| FR-CHAT-010 | Executed in M4.1; authoritative M4 allocation preserved |
| **HD-08b** | Exact targets: POI, POI OOXML and POI Scratchpad 5.5.1; remove poi-ooxml-schemas 4.1.2; XMLBeans 5.3.0; Commons Compress 1.28.0; Commons Collections4 4.5.0; PDFBox, FontBox and PDFBox IO 3.0.8; retain OkHttp 4.12.0; remove google-cloud-aiplatform 3.34.0 and the resulting unused Guava JRE path; Guava 33.8.0-android; FailureAccess 1.0.3; Angular framework and compiler-cli 20.3.36; Angular CLI and build 20.3.43; retain TypeScript 5.9.3, zone.js 0.15.1 and RxJS 7.8.2. Approval is subject to engineering verification; no substitution without authorization. See DEPENDENCY_TARGET_MATRIX.md. |
| Angular baseline | Angular 20 is the transitional M1.4 baseline. A 20 → 21 → 22 migration is planned within M2, before substantial production UI work. Exact migration targets need separate evidence-supported approval (DR-NG-MIG). |
| tar assessment / DR-TAR-01 | **Current (2026-12-11, activation authorization §7 and v0.5.1 overlay):** DR-TAR-01 is approved as a bounded temporary risk acceptance (22 IDs, `tar` 7.5.24, the documented development-only CLI 20.3.43 paths; expires at verified Angular 22 remediation or 2027-03-11, whichever is first). **AC-M1.4-03 remains OPEN**: the approval does not satisfy the criterion, and it does **not** make M2 eligible or authorize any M2 dependency exception. *Historical (v0.5):* compatibility assessment of patched `tar` 8.x was authorized in scratch only. It was done: no compatible target exists. No risk exception was approved then (DR-TAR-01 open). Development-only status alone is not grounds for acceptance. |
| Dependabot | Alert enablement approved **for owner execution**. Verified still disabled on 2026-12-11. |
| GitHub configuration | No changes by the agent to workflow permissions, branch protection or settings. REV-B2A-06: propose the smallest correction only (DR-DEPGRAPH-01). |
| HD-03 | Remove unlicensed third-party content from the tracked tree; no history rewrite |
| HD-11a | Interim API-key protection, constant-time comparison, rate limiting, daily call budget, secure defaults |
| FR-RET-019 / AC-FR-RET-019 | Explicit post-M19 traceability preserved |

### E.2 Open (see DECISION_GATES_REMAINING.md)

- B-WF-PKG: RESOLVED 2026-12-11. Carry-forward: the register `nav_group` and disposition update.
- DR-DEPGRAPH-01, DR-REV-A-02 and G1-REG (before or at G1). DR-TAR-01: approved 2026-12-11 (bounded; see section A).
- Pending after the G1 review (2026-12-11, docs/milestones/M1.4/G1_CORRECTIONS.md):
  - **DR-M2-ELIG**: whether M2 work may depend on M1 while AC-M1.4-03, AC-M1.1-07 and AC-M1 are OPEN. Not granted; DR-TAR-01 does not decide it.
  - **DR-NG-RESEQ** (*historical; APPROVED 2026-12-11 subject to DR-NG-MIG, see §F*) (proposed, PENDING OWNER APPROVAL): a bounded Angular-remediation package before other M2 work, to remove `tar` and close AC-M1.4-03 by verified remediation. It needs DR-NG-MIG targets. Not started.
  - **DR-BUDGET-01**: process-local daily budgets (restart, multiple instances). *Decided 2026-12-11, see §F.*
  - **DR-KB-PROV**: provenance and rights of `AppF_CreditRiskAssessment.docx` and `Applications.xlsx`. *Confirmed 2026-12-11, see §F.*
- DR-NG-MIG (M2).
- Implementation authorization itself (ACTIVATION_AUTHORIZATION_SCOPE.md).
- The milestone gates in section C of DECISION_GATES_REMAINING.md.

## F. Owner decisions recorded 2026-12-11 after the PR #16 merge (G1 post-merge)

Recorded from the owner's post-merge REV-B2A-06 instruction. PR #16 was merged manually by the owner as `41908998f99262598c7932af45bf845d191c2887` (tree `874a8f7`, accepted head `a6fcc37`). Post-merge CI run 48924124188: the 3 required checks passed. The full record and evidence are in `docs/milestones/M1.4/POST_MERGE_REV-B2A-06.md` §5. **G1 is not declared closed.**

### F.1 Approved or accepted (do not ask again)

| ID | Disposition |
|---|---|
| M1.4 | **Conditionally accepted** at its reviewed exact head `a6fcc37ea5dbce11b3b0af2019a799e11d44d387` |
| DR-NG-RESEQ | **Approved**: bounded Angular remediation before other M2 work, **subject to approval of the exact migration targets (DR-NG-MIG)**. Not started; no target chosen. |
| DR-BUDGET-01 | **Interim single-instance budgets accepted** (process-local, one demorag instance as a deployment constraint). Durable and distributed budgets are **allocated to M3.1**. |
| G1 remaining-work allocations | **All approved** as listed in G1_CORRECTIONS.md §6.7. Criteria stay OPEN or PARTIAL until evidenced. The AC-FR-KB-004 row offers two alternatives; the choice between them is not recorded. |
| DR-KB-PROV | **Confirmed**: synthetic provenance and redistribution rights of `AppF_CreditRiskAssessment.docx` and `Applications.xlsx`. They stay tracked. |
| Wireframe dispositions | **Approved**: the six reassessed dispositions (WF-006/007/008/011/019/022) and the eight navigation sections of the v1.0 prototype |
| M1.4 deviation 3.1 | **Accepted**: the interim servlet-filter security architecture (`ApiKeyFilter`) until M3.2 OIDC |
| Obligations | **Preserved**: Dependabot alert enablement (owner action) and dependency submission (REV-B2A-06) |

### F.2 Still open

- AC-M1.4-03 (DR-TAR-01 does not satisfy it), AC-M1.1-07, aggregate AC-M1 and every other partial criterion
- REV-B2A-06: the correction is proposed in the post-merge corrective PR. It closes only on a successful snapshot submission on `main`.
- DR-M2-ELIG, DR-NG-MIG, DR-REV-A-02 and G1-REG
- G1 closure

## G. Owner decisions recorded 2026-12-12 (G1 closure and the bounded Angular remediation)

Recorded from the owner's Wave 2 DR-NG-MIG instruction and the escalation resolution of 2026-12-12. Evidence: `docs/milestones/M2/ANGULAR_REMEDIATION.md` (§9 G1 closure, §2–§6 remediation) and `docs/milestones/M1.4/POST_MERGE_REV-B2A-06.md` §7. Sections E and F are kept as historical records; where they say "open" for an item below, this section supersedes them.

### G.1 Decided

| ID | Disposition |
|---|---|
| REV-B2A-06 | **CLOSED**. Run 48936343796 attempt 2 on `main` @ `7d3b6e0`; dependency-submission job 150514590316 succeeded and created the snapshot (2026-12-12T05:42:23.401Z; no HTTP status is printed or claimed). |
| G1 | **CONDITIONALLY_CLOSED**. M1.4 CONDITIONALLY_ACCEPTED, MERGED AND POST-MERGE VERIFIED. PR #16: head `a6fcc37`, merge `4190899`, tree `874a8f7`. PR #17: head `d00bf81`, merge `7d3b6e0`, tree `0528ff3`. Required jobs 150514591865, 150514591032 and 150514619374 succeeded. |
| DR-NG-MIG | **Approved**: final Angular framework and compiler-cli 22.3.3, CLI and build 22.3.1, TypeScript 6.0.3, zone.js 0.16.3, RxJS 7.8.2, Node 24.24.0. **D1**: intermediate framework and compiler-cli 21.2.27, CLI and build 21.2.33, as a **non-releasable transitional checkpoint** (local only; never a remote head). Its gate failure must be exactly the 21 known `tar` High advisories of the DR-TAR-01 inventory. This is not a security acceptance and not a new exception. **Status: IMPLEMENTED** on `feature/m2-angular-dependency-remediation`, awaiting independent review. |
| D2 | `istanbul-lib-instrument` **6.0.3** (exact), a direct development-only dependency for the existing Karma coverage integration |
| D3 | `engines.node` `^22.22.3 \|\| ^24.15.0`. CI Node pin 24.24.0. Keep the behaviour-preserving schematic edits (`withXhr()`, `ChangeDetectionStrategy.Eager`). Drop the schematic's diagnostic suppression. |
| DR-NG-RESEQ | Executed as the bounded package above, before any other M2 work |
| DR-TAR-01 | **RETIRED 2026-12-12** on the remediation branch (no `tar` in the Angular 22 graph; RETIREMENT_READY verified first). The retirement is pinned in `check-npm-audit.py`. It stays ACTIVE on `main` until that PR is merged. It was never broadened or extended. |
| DR-REV-A-02 | The owner's Wave 2 instruction (§11) names the DebugController runtime exclusion (explicit development profile and localhost boundary) as approved architecture to preserve. It is preserved. REV-A-02 is not closed by this record. |

### G.2 Still open

- **AC-M1.4-03**: the remediation evidence exists on the branch. The criterion stays OPEN until independent review, owner acceptance, manual merge and successful post-merge verification.
- AC-M1.1-07 (OPEN_NOT_AUTHORIZED), aggregate AC-M1, and every other partial criterion.
- **DR-M2-ELIG**: general M2 is not eligible. Reconcile it after the remediation PR is accepted, merged and post-merge verified.
- **G1-REG**: the register status updates are carried forward. The JSON registers are unchanged.
- Dependabot alerts: verified enabled on 2026-12-12 (the alert API answers). Owner action: dismiss the alert on the deliberate negative fixture `scripts/ci/enforcer-fixtures/guava-jre/pom.xml` (GHSA-xxph-c9ww-hj94), or exclude the fixture from Dependabot.

## H. Owner decisions recorded 2026-12-12 (PR #18 post-merge release and authorization toward G2)

Recorded from the owner's instruction "Release Conditional Authorization and Proceed to G2" of 2026-12-12. Sections E–G are kept as historical records. Where they say "open" or "not eligible" for an item below, this section supersedes them.

### H.1 PR #18 post-merge integrity (verified 2026-12-12, read-only)

| Fact | Value |
|---|---|
| `main` | `3f6de09f4fbc7b7f542f13e442859271929e3a50` (squash merge of PR #18; parent `7d3b6e0c4375887d1d080f85701ae231d5bceedf`) |
| Accepted head | `ad9eb310e94c68d1a84aaaea675e56c29de1f061` |
| Tree | `6b1a5585b54e9cb4d29b2377d7b35ddc0a4e2e72`, identical on the accepted head and on `main` |
| Post-merge workflow | Run 49002881229 ("Java CI with Maven", push, head `3f6de09`): **success** |
| Ruleset 9185384 (`mainprotect`) | Enforcement **active**; strict required status checks (Hygiene, Build and test JDK 21, Enforcer JDK 25); deletion, non-fast-forward and pull-request rules; **0 bypass actors** |

### H.2 Decided

| ID | Disposition |
|---|---|
| Bounded Angular remediation (DR-NG-RESEQ package) | **CLOSED**: merged as PR #18 and post-merge verified (H.1) |
| AC-M1.4-03 | **SATISFIED** by verified remediation: 0 High/Critical npm advisories with no exception, Maven 0, on `main` @ `3f6de09` |
| DR-TAR-01 | **RETIRED** on `main` (it was never broadened or extended) |
| DR-NG-MIG | **CLOSED** (approved targets implemented and merged) |
| DR-NG-RESEQ | **CLOSED** |
| REV-B2A-06 | **CLOSED** (unchanged from §G.1) |
| DR-M2-ELIG | **APPROVED_CONDITION_SATISFIED**: the remediation was accepted, merged and post-merge verified |
| General M2 | **AUTHORIZED_TO_PROCEED**, with M3.1 and M3.2 toward G2, in one consolidated G2 draft PR. Mandatory approvals stay mandatory: detailed architecture approval (AC-M2-01), DR-BL-0, HD-14, HD-11b and exact dependency targets |

### H.3 Preserved (not changed by this record)

- AC-M1.1-07: **OPEN_NOT_AUTHORIZED** (no protected legacy database access).
- Aggregate AC-M1: **OPEN**.
- G1: **CONDITIONALLY_CLOSED**.
- G1-REG and every carry-forward obligation (register status updates, the Dependabot fixture owner action, REV-A-02, the section C external verifications).
- Constraints: no protected legacy database access, no paid or external provider calls, no model training, no production deployment, no automatic merge.

### H.4 Opened for G2

Evidence-dependent decisions consolidated in `docs/milestones/G2/G2_DECISION_PACKAGE.md`. Each blocks only the work that depends on it.
