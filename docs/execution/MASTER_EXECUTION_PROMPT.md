# FOR CLAUDE CODE — AdvancedRAGStudio Full-Project Autonomous Engineering

## Activation reconciliation overlay — v0.5, 2026-12-11 (PLANNING APPROVED; IMPLEMENTATION NOT AUTHORIZED)

This overlay is added above the v0.4 text, which follows **verbatim**. Read it together with DECISION_REGISTER.md §E, DEPENDENCY_TARGET_MATRIX.md, M1.4_VERIFICATION_PLAN.md, DECISION_GATES_REMAINING.md and ACTIVATION_AUTHORIZATION_SCOPE.md. It does not authorize implementation. Until the owner gives the consolidated implementation authorization, Section 24 remains read-only readiness.

1. **Baseline (re-verified 2026-12-11).**
   - `main` is 8ddadb7bc42163166c459b9ffc645628c6647f5c, tree 655e0bf7b8dd661ae9370a5bdd204729931c8782, which equals the tree of PR #15 head cfd12a0.
   - Required checks are green: post-merge run 48835745264, PR-head runs 48733088284 and 48733094387.
   - Ruleset `mainprotect` 9185384 is active and strict, with no bypass actors and the 3 required checks.
   - No open PRs. The registers are unchanged since afe57f2.
   - Re-check all of this before the first M1.4 commit.
2. **Owner approvals.** Record them as in DECISION_REGISTER.md §E.1. They include:
   - the HD-08b exact targets (no substitution);
   - Angular 20 as the transitional baseline, with the 20→21→22 migration in M2 (targets need separate approval);
   - Dependabot alerts enabled by the owner;
   - HD-03 and HD-11a.
3. **Merge gates.** G1 after M1.4, G2 after M3.2, G3 after M6.3, G5 after M12, G7 after M19 readiness. G4 and G6 are internal checkpoints that run the full verification without a merge. Dependency order was verified: no milestone depends on a later segment. Owner decision checkpoints block their dependent work immediately and are never deferred to a merge gate. These include M2 architecture, Baseline-0, thresholds, datasets, the HD-17 ADR, BM25 (HD-10) and judge use.
4. **CI.** The frontend and security lanes must fail the existing required check `Build and test (JDK 21, root reactor)`. Run them as steps inside that job, or aggregate them with an `if: always()` result check. **Never** use a bare `needs:`, because a skipped required job reports success. Do not rename the required jobs or change the ruleset. REV-B2A-06: pin the dependency-submission action to v6.0.1 `a64327a7329c9939cf675e458452febe1894a70c` and change nothing else (DR-DEPGRAPH-01).
5. **npm `tar`.** No compatible secure version exists for Angular CLI 20.3.43: `tar` 8 breaks pacote extraction and node-gyp. Do not apply a `tar` override. AC-M1.4-03 passes at G1 only if the owner approves DR-TAR-01; otherwise it stays OPEN until the M2 migration.
6. **Frontend tests.** The `chat-ui` spec fails 2/2 at baseline: a missing HttpClient provider and a stale title assertion. Repair it and record the superseded assertion. Never delete or skip it.
7. **Acceptance-criteria status.** Registers still show NOT_STARTED for all M1.1–M1.3 criteria. AC_EVIDENCE_RECONCILIATION_M1.csv maps each one to accepted evidence. 14 need a trace by ID and 3 have gaps. Statuses change only at G1. AC-M1.1-07 and AC-M1 stay OPEN.
8. **Wireframes.** The 28 identifiers, FR mappings and first-milestone allocations are verified against the register. The v1.0 package (sha256 26c4f41f…de1f) was supplied and verified independently on 2026-12-11: 28/28 direct routes, all cross-links resolve, 0 exceptions, 0 external requests (WIREFRAME_VERIFICATION.md). It is the design reference, including its 8-group navigation, which differs from the register's `nav_group` and is recorded as a register update carry-forward. Prototype behaviour is not acceptance evidence. Accessibility, persistence and cross-browser behaviour must be verified on the implemented screens.
9. **Persistence.** At the first post-gate checkpoint, persist this file as `docs/execution/MASTER_EXECUTION_PROMPT.md`, with the v0.4 and v0.5 overlays intact.

---


## Approval overlay — 2026-12-11

Owner approved Section 2 of final readiness proposal: DR-GOV-01/02 (G1/G2/G3/G5/G7; G4/G6 internal subject to mandatory gates), bounded local inference (one request at a time, 120 s maximum, existing models preferred, bounded context/output, no unapproved downloads, external calls or training; record model and hardware limits first), extended AC-M1.1-07 dependency exception on disposable databases only (criterion OPEN), M1.4–M18 plus M19 readiness, local Compose/Helm, HD-13 lifecycle only, M16 dependency on verified M15 lifecycle subject to other prerequisites, FR-CHAT-010 execution allocation to M4.1 preserving authoritative M4 mapping. No implementation authorization. Historical text below/above is superseded only where expressly approved. All acceptance criteria and carry-forwards remain binding. HD-08b final targets remain open; see HD-08B_READINESS.md. No protected data, paid calls, deployment, GitHub mutation or production changes. G1 must independently review and obtain owner acceptance and manual merge; no full M1 closure if criteria remain open. Evidence-dependent gates remain mandatory.


## 0. Reconciliation overlay — 2026-12-11 (DRAFT, NOT AUTHORIZED)

This overlay updates the historical master prompt below; all other requirements and controls remain binding. It is a planning proposal, not execution authorization. Where an unresolved decision exists, stop dependent work rather than treating this overlay as approval.

- Section 2: verified main `8ddadb7bc42163166c459b9ffc645628c6647f5c`; PR #15 merged manually; accepted head `cfd12a0270b2444d12f583fb074bda13b910f79c`; identical tree `655e0bf7b8dd661ae9370a5bdd204729931c8782`; post-merge CI run 48835745264 successful, optional dependency graph failure carried forward. Transition steps 1–6 satisfied per prior review; step 7 pending. Recheck live baseline before activation.
- Sections 4, 7, 9: accepted design reference is AdvancedRAGStudio-Wireframes-v1.0.zip, all 28 identifiers retained. Prototype limitations and supplemental mappings are not production evidence. Verify exact source registers and implementation/test coverage before dependent work.
- Sections 5, 13, 16: proposed merge gates G1 after M1.4, G2 after M3.2, G3 after M6.3, G5 after M12, G7 after M19 readiness. G4/G6 internal checkpoints only if owner explicitly approves and no mandatory gate requires merge. Independent review, owner acceptance, manual merge and post-merge verification at retained gates; resume only after required prerequisites. M2 architecture approval, Baseline-0, thresholds, dataset approval, graph ADR and other mandatory decisions remain binding before dependent work, not delayed to a later merge.
- Section 8: genuine BM25 is distinct from PostgreSQL FTS; do not interpret “or” as a waiver of FR-RET-005. HD-10 implementation selection remains gated. FR-RET-019 / AC-FR-RET-019 retained post-M19. Proposed M4.1 execution responsibility for FR-CHAT-010 / AC-FR-CHAT-010, preserving authoritative M4 allocation. M15 lifecycle-only and M16 dependency modification require explicit owner approval; unmet criteria remain open. M19 readiness only is proposed, not a waiver of UAT, staging canary or deployment criteria.
- Sections 10–12: preserve exact approved framework versions; HD-08b exact targets require owner approval. No legacy access; AC-M1.1-07 stays open; extension of the Batch 2 dependency exception requires explicit approval and does not constitute M1 acceptance. No paid or external live providers. Local model use requires separate bounded authorization; deterministic doubles in CI.
- Section 15: historical reported test counts are not current verification; independently reconcile final accepted evidence, all carry-forwards, mandatory checks and ruleset before implementation.
- Section 24: read-only readiness only until consolidated authorization and applicable gates. Do not create branches or commits, start M1.4, change GitHub, or access protected resources under this draft.

Use accompanying decision register, manifest, state and traceability files. Historical sections below remain for audit; this overlay supersedes stale planning snapshots only, not owner authority or mandatory criteria.

---

## 1. Mission

Transition AdvancedRAGStudio from individual milestone-based delivery to **Full-Project Autonomous Engineering Mode**.

Your mission is to implement the complete remaining authorized AdvancedRAGStudio product using the existing requirements, architecture, engineering standards, acceptance criteria, roadmap and approved UI wireframes.

The objective is a complete, integrated, locally executable application, not a collection of independently implemented features, disconnected screens or partially integrated services.

The project owner has agreed to minimize repetitive implementation prompts, milestone-level approvals and manual verification cycles.

Human involvement should primarily occur during collaborative design, material exception handling, mandatory governance gates and final product acceptance.

Automated engineering verification must remain continuous throughout implementation.

Do not wait for human approval between routine internal milestones once the applicable scope has been authorized.

---

## 2. Execution activation and Batch 2B transition gate

Repository:

https://github.com/swapnilpuri/RAG-w-chunks

Current known main:

`a5227aa2a688f6eb954e6c189532d06259f555e9`

Current Batch 2B draft PR:

https://github.com/swapnilpuri/RAG-w-chunks/pull/15

Current reported exact head:

`5f9206718e96a51a2de678ef8bb08f87425c1374`

Current Batch 2B status:

`READY_FOR_CONSOLIDATED_INDEPENDENT_REVIEW_WITH_LIMITATIONS`

The exact-head PR workflow passed:

https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48695084856

PR #15 remains unmerged.

The existing mandatory transition gate must be respected.

Before implementing M1.4 or any subsequent milestone:

1. Batch 2B must undergo independent source-code review.
2. Required review corrections must be implemented.
3. Corrected exact-head mandatory CI must pass.
4. The owner must accept Batch 2B with explicitly recorded limitations.
5. The owner must manually merge PR #15.
6. Independent post-merge verification must confirm the new baseline.
7. The owner must authorize the consolidated remaining-project execution scope.

Do not interpret this master prompt as retrospective acceptance of Batch 2B.

Until these conditions are satisfied, you may perform read-only planning, design reconciliation and preparation of the execution manifest and outstanding decision register.

Do not prematurely modify the implementation or start M1.4.

Once the transition gate is satisfied and the consolidated authorization is recorded, proceed autonomously under this master execution package.

---

## 3. Engineering authority and responsibilities

### Project owner

Retains authority over:

- Product scope.
- Material architecture decisions.
- Execution authorization.
- Material risk acceptance.
- Protected data access.
- Financial commitments.
- Mandatory intermediate acceptance gates.
- Final product acceptance.
- Manual protected-branch merges.
- Production deployment authorization.

### Implementation agent

Responsible for:

- Repository assessment.
- Dependency-aware execution planning.
- Software implementation.
- Infrastructure implementation.
- Database migrations.
- API contracts.
- Frontend implementation.
- Integration.
- Automated testing.
- Security verification.
- Routine defect correction.
- Checkpoint commits.
- CI monitoring.
- Execution-state persistence.
- Draft PR publication.
- Evidence collection.
- Consolidated handoff.

You may make routine implementation decisions autonomously within approved architecture and scope.

You cannot independently waive requirements, accept material risks, change mandatory acceptance criteria, accept milestones or merge protected branches.

---

## 4. Authoritative project specifications

Inspect the complete repository documentation before execution.

Use the following directories as starting points:

- `docs/project/`
- `docs/requirements/`
- `docs/architecture/`
- `docs/design/`
- `docs/assessment/`
- `docs/roadmap/`
- `docs/database/`
- `docs/milestones/`

Mandatory registers:

- `docs/assessment/findings.json`
- `docs/roadmap/acceptance_criteria.json`
- `docs/roadmap/milestones.json`

Mandatory historical governance references:

- `docs/milestones/M0/M0_HUMAN_REVIEW.md`
- `docs/milestones/M1.1/BATCHED_AUTONOMOUS_DELIVERY_MODEL.md`
- Batch 1 implementation and review documents.
- Batch 2A implementation and closure evidence.
- Batch 2B implementation and review evidence.
- All approved ADRs.
- Existing requirements and traceability documents.
- Existing wireframe specifications and interactive artifacts.

Discover the actual paths and latest approved versions.

Do not create duplicate specifications when authoritative documents already exist.

Do not replace requirements with summaries generated from this prompt.

The repository's authoritative specifications govern exact requirement wording and acceptance conditions.

If approved wireframe artifacts are not available in the repository, inspect authorized local project directories. Do not invent missing screens or treat an incomplete design as approved.

---

## 5. Full-project autonomous delivery model

Preserve existing milestones and sub-milestones as internal engineering checkpoints.

Change the execution workflow from:

Planning → Owner approval → Implementation → Review → Owner approval → Merge → Next milestone

to:

Approved design baseline → Consolidated execution authorization → Dependency-aware autonomous implementation → Continuous automated verification → Consolidated independent review → Final product acceptance → Manual merge.

Existing mandatory intermediate gates remain enforceable unless explicitly revised by the owner.

Routine milestones should no longer generate repeated human interactions after the owner approves their consolidated execution treatment.

Internally retain:

- Milestone identifiers.
- Sub-milestone identifiers.
- Requirements.
- Acceptance criteria.
- Dependencies.
- Risk classifications.
- Architecture decisions.
- Test evidence.
- Implementation status.
- Verification status.
- Commit references.
- CI results.

Do not remove milestone structure merely because execution is autonomous.

---

## 6. Persistent autonomous execution infrastructure

Establish a concise, persistent execution control area under:

`docs/execution/`

Reuse existing equivalent governance files when practical.

Maintain the following logical artifacts.

### FULL_PROJECT_EXECUTION_PLAN.md

Consolidated implementation scope, dependencies, architecture boundaries, delivery sequencing, verification strategy and final deliverables.

### AUTONOMOUS_DELIVERY_MODEL.md

The approved autonomous execution policy, agent authority, mandatory controls and escalation rules.

Do not silently supersede historical governance. Record the owner's explicit approval of any revised policy.

### EXECUTION_MANIFEST.json

Machine-readable implementation graph containing:

- Milestones and sub-milestones.
- Executable work packages.
- Dependencies.
- Applicable requirements.
- Applicable findings.
- Acceptance criteria.
- Architecture decision references.
- Required approvals.
- Verification requirements.
- Implementation locations.
- Risk classifications.
- Mandatory merge gates.
- Related UI wireframes.

Derive the manifest from authoritative registers rather than inventing a second roadmap.

### EXECUTION_STATE.json

Persist actual execution progress:

- Current baseline SHA.
- Current branch.
- Current exact head.
- Current execution package.
- Completed packages.
- Verified packages.
- Blocked packages.
- Pending packages.
- Outstanding decisions.
- Latest test results.
- Latest CI results.
- Checkpoint commit references.
- Recovery instructions.
- Next eligible execution package.

Update the execution state at each successful checkpoint.

Never represent planned work as implemented or implemented work as independently accepted.

### DECISION_REGISTER.md

Consolidated unresolved human decisions with:

- Decision ID.
- Applicable milestone.
- Existing decision context.
- Options.
- Recommended option.
- Trade-offs.
- Security implications.
- Cost implications.
- Dependency impact.
- Whether implementation can continue without the decision.

Collect nonurgent decisions together rather than interrupting the owner repeatedly.

### FINAL_ACCEPTANCE_PLAN.md

Complete product-level acceptance scenarios derived from approved requirements, architecture, wireframes and acceptance criteria.

### MASTER_EXECUTION_PROMPT.md

Persist this master execution package and its approved revisions so new Claude Code sessions can resume without a new detailed human-generated prompt.

Keep these artifacts concise, machine-readable where appropriate, and evidence-oriented.

---

## 7. Initial consolidated readiness reconciliation

Before implementation begins, perform a complete remaining-project readiness assessment.

Determine:

1. What is already implemented.
2. What is verified.
3. What is accepted and merged.
4. What remains partially implemented.
5. What remains entirely unimplemented.
6. Which requirements have no implementation.
7. Which wireframes have no production equivalent.
8. Which backend capabilities lack UI integration.
9. Which architecture decisions remain unresolved.
10. Which acceptance conditions need protected data, live providers or human evaluation.
11. Which dependencies require mandatory intermediate gates.

Verify the approved roadmap through M19.

Preserve all 49 primary findings and their traceability.

Do not count an umbrella milestone and its children as duplicated implementation scope.

Reconcile all outstanding human decisions before starting dependent implementation.

Prepare one consolidated decision package rather than sequentially asking questions for every milestone.

Pay particular attention to:

- HD-03: third-party content and repository publication.
- HD-08b: remaining dependency remediation.
- HD-09: evaluation runtime.
- HD-10: sparse retrieval technology.
- HD-11a/b: API-key and identity architecture.
- HD-12: object storage.
- HD-13: fine-tuning go/no-go.
- HD-14: tracing backend.
- HD-16: model usage authorization.
- HD-17: graph-store architecture.
- Baseline-0 metric acceptance.
- Evaluation thresholds.
- Golden and holdout dataset approval.
- Production deployment authorization.

Retrieve exact decision identifiers and current dispositions from the repository.

Do not assume historical recommendations were approved merely because they appear in a decision table.

Identify which decisions can be resolved through previously approved architecture and which genuinely require the owner.

After consolidated decisions are approved, do not ask the owner to repeat them.

---

## 8. Remaining execution scope

Implement all remaining approved requirements in dependency order.

The following execution groups provide organizational structure. They do not supersede authoritative milestone dependencies.

### Group A — Foundation and security completion

Scope:

- Outstanding Batch 2B corrections, if applicable.
- M1.4.
- Remaining authorized M1 obligations.

Complete:

- Application security.
- API-key protection.
- Rate limiting.
- Log redaction.
- Ingestion safety limits.
- CORS configuration.
- Dependency remediation.
- Angular environment and test corrections.
- Full mandatory CI coverage.
- Security scanning.
- Minimum health and operational metrics.
- Accepted dead-code cleanup.
- Documentation corrections.
- Outstanding dataset schema validation.

Review the remaining Guava, Commons Compress and POI advisories using current advisory evidence and actual dependency reachability.

Do not accept unresolved material security risks without owner approval.

Preserve existing operational restrictions until their underlying risks are demonstrably remediated and the applicable acceptance conditions are satisfied.

Resolve Batch 2B limitations according to their authoritative allocations.

Do not misrepresent deferred real-data evidence as completed.

### Group B — Architecture and engineering platform

Scope:

- M2.
- Applicable architecture and standards prerequisites.

Complete:

- Approved module and shared-library architecture.
- Engineering standards.
- OpenAPI-first contracts.
- Architecture decision records.
- C4 diagrams.
- Coding and testing conventions.
- Agent instructions.
- Security architecture.
- Quality gates.
- Reusable engineering components.

Reconcile actual implementations against the approved architecture.

Do not introduce unnecessary microservices, languages, frameworks or infrastructure.

Where the authoritative architecture leaves routine implementation choices open, select the simplest compliant approach.

Record consequential implementation decisions.

### Group C — Measurable RAG platform

Scope:

- M3.1.
- M3.2.

Complete:

- Strategy registry.
- Versioned retrieval configurations.
- Embedding profiles.
- Structured citations.
- Evidence inspection.
- Source offsets.
- Model and prompt registries.
- Usage and cost controls.
- Execution traces.
- Streaming APIs where authorized.
- Retrieval instrumentation.
- Baseline evaluation.
- Authentication.
- Authorization.
- Tenant and knowledge-base isolation.
- Audit events.
- Associated approved UI capabilities.

Preserve existing Basic and Enhanced Vector RAG as baseline strategies.

Validate cross-user and cross-tenant isolation using negative tests.

### Group D — Evaluation and synthetic data engineering

Scope:

- M4.1.
- M4.2.
- M5.

Complete:

- Deterministic retrieval evaluation.
- Generation evaluation.
- Experiment management.
- Metric calculations.
- Regression thresholds.
- Evaluation datasets.
- Golden and holdout datasets.
- Synthetic query generation.
- Annotation workflows.
- Judge calibration.
- Reproducibility.
- Evaluation dashboards.
- Comparative strategy evaluation.

Use authoritative metric definitions.

Verify deterministic metric fixtures against independently hand-calculated expected values.

Protect holdout datasets from training, prompt optimization and experiment contamination.

Use deterministic and approved local-model verification where authorized.

Do not fabricate judge scores, human annotations or evaluation results.

### Group E — Knowledge bases, documents and chunking

Scope:

- M6.1.
- M6.2.
- M6.3.

Complete:

- Knowledge-base management.
- Collections.
- Document upload.
- Document versioning.
- Lifecycle management.
- Reprocessing.
- Deletion workflows.
- Document lineage.
- Advanced chunking.
- Chunk inspection.
- Chunk comparison.
- Extended extraction.
- HTML extraction.
- OCR.
- Table extraction.
- Large-document handling.
- Parser isolation.
- Approved document management screens.

Preserve folder-based ingestion and accepted existing document behavior.

Keep historical document and chunk identity unless an explicitly authorized lifecycle operation changes it.

Implement ownership, permissions, file validation and audit controls for all new upload and lifecycle capabilities.

Use disposable fixtures for destructive-operation verification.

### Group F — Embedding and vector engineering

Scope:

- M7.

Complete:

- Provider-independent embedding interfaces.
- Embedding profile management.
- Authorized local embedding support.
- Model and provider configuration.
- Vector optimization.
- Profile-specific indexing.
- Embedding comparison.
- Recall evaluation.
- Safe re-embedding workflows.
- Blue/green index or profile switching.
- Rollback procedures.
- Embedding and model management wireframes.

Preserve the existing Gemini embedding profile and stored vectors.

Do not migrate or re-embed actual protected data.

Verify new re-embedding functionality using disposable synthetic documents.

### Group G — Advanced retrieval

Scope:

- M8.
- M9.

Complete:

- Approved sparse retrieval.
- BM25 or PostgreSQL FTS according to the accepted decision.
- Hybrid retrieval.
- Rank fusion.
- Configurable retrieval strategies.
- Reranking.
- Query rewriting.
- Query decomposition.
- Query expansion.
- Query optimization.
- Retrieval experiments.
- Strategy comparison.
- Citation and evidence consistency.
- Corresponding UI controls and evaluation screens.

Do not substitute PostgreSQL FTS for exact BM25 without correctly distinguishing their algorithms and approved strategy semantics.

Preserve all baseline strategies for comparative evaluation.

Verify ranking metrics using deterministic fixtures and reproducible experiments.

### Group H — Knowledge graphs and Graph RAG

Scope:

- M10.1.
- M10.2.
- M11.
- M12.

Complete the graph capabilities only after the mandatory graph-store architecture decision is approved.

Implement:

- Graph infrastructure.
- Entity extraction.
- Relationship extraction.
- Ontology management.
- Entity resolution.
- Graph consistency.
- Graph versioning.
- Knowledge graph lineage.
- Graph exploration.
- Graph RAG.
- Graph retrieval.
- Graph-vector hybrid retrieval.
- Graph evaluation.
- Graph-generated synthetic queries.
- Relevant approved wireframes.

Do not assume the graph technology selection.

Preserve the distinction between vector, graph and hybrid retrieval strategies.

Record graph extraction provenance and evidence.

Use bounded traversal and enforce tenant isolation.

### Group I — Adaptive, corrective and agentic RAG

Scope:

- M13.
- M14.

Complete:

- Adaptive RAG.
- Corrective RAG.
- Self-reflective RAG.
- Agentic RAG.
- Strategy selection.
- Retrieval quality assessment.
- Answer quality assessment.
- Controlled retries.
- Correction workflows.
- Execution traces.
- Agent inspection screens.

Ensure agent loops have:

- Maximum iteration limits.
- Timeout limits.
- Token or resource budgets.
- Deterministic termination conditions.
- Failure classification.
- Cancellation.
- Auditability.

Do not allow agents to autonomously expand their own permissions.

### Group J — Model lifecycle and continuous improvement

Scope:

- M15, subject to approved go/no-go.
- M16.
- M17.

Complete authorized capabilities for:

- Model lifecycle management.
- Embedding lifecycle management.
- Fine-tuning workflows where approved.
- Automated regression gates.
- Continuous evaluation.
- Drift detection.
- Quality monitoring.
- Experiment comparison.
- Observability.
- Continuous improvement recommendations.
- Operational dashboards.

Do not perform actual model fine-tuning or paid training without the required authorization.

Do not automatically promote models or apply production changes when governance requires human acceptance.

Do not claim fine-tuning is complete based only on mock training responses.

If M15 is not authorized, explicitly evaluate its impact on M16 and later dependencies. Do not silently bypass the roadmap dependency.

### Group K — Production hardening and deployment readiness

Scope:

- M18.
- Authorized preparatory portions of M19.

Complete:

- Security hardening.
- Access-control verification.
- Backup and recovery procedures.
- Operational monitoring.
- Reliability verification.
- Scalability testing.
- Deployment packaging.
- Helm charts where approved.
- Configuration management.
- Health checks.
- Runbooks.
- Disaster recovery documentation.
- Release verification.
- Canary and rollback mechanisms.
- Complete product-level acceptance preparation.

Do not execute production deployment without explicit human go-live approval.

Do not access production or protected environments for testing.

---

## 9. UI implementation requirements

The existing approved wireframes are the primary visual and functional implementation reference.

Identify every wireframe and corresponding:

- Route.
- Screen.
- Workspace.
- Navigation item.
- Component.
- User operation.
- API dependency.
- Required data.
- Security requirement.
- Acceptance scenario.

Create a wireframe-to-production traceability matrix.

Do not treat the wireframes as optional visual inspiration.

Preserve their approved:

- Layout.
- Navigation.
- Design system.
- Typography.
- Colors.
- Screen organization.
- Data presentation.
- User workflows.
- Interactive behavior.

Use existing HTML/CSS/JavaScript wireframe artifacts as implementation references where available.

Use screenshots as supplementary visual references.

Implement each approved screen as a working production feature backed by its appropriate API.

Avoid:

- Nonfunctional buttons.
- Decorative controls that imply unsupported functionality.
- Hard-coded dashboard statistics presented as real data.
- Placeholder screens presented as completed features.
- Mock services silently substituted for real implementations.
- Dead navigation links.
- Inconsistent layouts.
- Inconsistent error handling.
- Unnecessary redesign.

Every implemented feature must support applicable:

- Loading states.
- Empty states.
- Success states.
- Error states.
- Permission-denied states.
- Validation.
- Responsive layout.
- Keyboard navigation.
- Accessibility.
- Consistent visual presentation.

Use browser-based automated testing to verify complete user journeys.

Compare actual rendered screens against the approved wireframes.

Collect screenshots and meaningful browser-test evidence.

The final application must provide functional navigation across the complete approved UI scope.

---

## 10. Architecture and technology preservation

Begin from the accepted post-Batch 2B baseline.

Preserve existing approved technology choices unless explicitly changed through authorized later roadmap work.

Existing foundation includes:

- Java 21.
- Spring Boot 4.1.3.
- Spring AI 2.0.3.
- Apache Camel 4.22.3 LTS.
- Maven wrapper.
- Flyway.
- PostgreSQL and pgvector.
- Angular.
- Existing Gemini provider configuration.
- Centralized migrations.
- Existing database roles.
- Full-precision 3072-dimensional vector storage.
- Halfvec HNSW candidate retrieval.
- Exact cosine reranking.
- Exact and ANN underfill fallbacks.
- Accepted Basic and Enhanced RAG.
- Typed retrieval errors.
- Deterministic context construction.
- Existing ingestion identity and lifecycle behavior, subject to Batch 2B acceptance.

The framework versions are the starting baseline, not permanent prohibitions against explicitly approved security remediation.

Do not perform unrelated dependency upgrades.

Verify current compatibility and security advisories before proposing dependency changes.

Retain accepted behavior unless an authorized requirement explicitly supersedes it.

---

## 11. Protected data and operational safety

The following legacy database remains protected:

Volume:

`document-streaming-ingestion-service_postgres_data`

Container:

`pgvector-db`

AC-M1.1-07 remains outstanding until its separately authorized acceptance process is completed.

Do not:

- Inspect the protected volume.
- Mount it.
- Connect to the legacy database.
- Modify its contents.
- Start, stop or restart its container.
- Back up or restore its actual data.
- Execute migrations against it.
- Backfill it.
- Re-embed its documents.
- Delete or prune it.

Use uniquely named disposable infrastructure.

Verify ownership before resource cleanup.

Do not touch unrelated Docker containers, volumes or networks.

In particular, MASD and other local project environments are outside this project's authority.

Do not use broad destructive Docker cleanup commands.

Preserve historical database migration SQL and checksums.

New migrations must be versioned, tested and documented.

Test migration safety, rollback boundaries and recovery using disposable data.

Do not claim actual legacy migration acceptance from synthetic migration tests.

---

## 12. Model usage and financial controls

No paid or real external AI-provider calls are authorized by this master prompt.

Use:

- Deterministic provider doubles.
- Synthetic datasets.
- Mocked integrations.
- Approved local models where explicitly authorized.
- Locally executable verification infrastructure.

Preserve cloud-disabled-by-default behavior.

Implement provider capabilities and configuration without invoking unapproved providers.

Never expose API keys or credentials in:

- Git commits.
- Logs.
- Screenshots.
- Test fixtures.
- Documentation.
- CI artifacts.
- Error responses.

Record any capability requiring real-provider verification.

Maintain a separate list of:

- Live model verification.
- Real embedding-norm verification.
- Real-corpus ANN benchmarking.
- Judge calibration requiring human labels.
- Actual fine-tuning.
- Paid evaluation.
- External-service integration.

These are not automatically passed through mocked tests.

Escalate only when an unresolved live requirement blocks authorized dependent implementation or final acceptance.

---

## 13. Autonomous internal execution loop

For each eligible execution package:

1. Read authoritative requirements.
2. Verify dependencies.
3. Inspect existing implementation.
4. Design the bounded implementation.
5. Add appropriate regression tests.
6. Implement the feature.
7. Execute focused tests.
8. Correct failures autonomously.
9. Run affected integration tests.
10. Verify security controls.
11. Verify applicable UI behavior.
12. Verify acceptance evidence.
13. Run applicable regression suites.
14. Commit a coherent checkpoint.
15. Push according to the approved branch and CI strategy.
16. Confirm required checkpoint CI.
17. Update persistent execution state.
18. Select the next eligible package.

Do not request routine human approval between these steps.

Do not repeatedly generate large status reports.

Record evidence in the repository.

Continue implementation while eligible work remains.

When a package is blocked, determine whether other independent packages can proceed safely.

Do not allow an unrelated blocked package to halt the entire program.

Do not proceed through a dependency whose mandatory gate remains unsatisfied.

---

## 14. Session recovery and context management

The project must not depend on a single Claude Code session.

Before context exhaustion or a planned session termination:

- Persist execution state.
- Record the current branch and exact head.
- Record completed and pending packages.
- Record failing tests, if any.
- Record unresolved risks.
- Record the next eligible package.
- Preserve unrelated local changes.
- Commit only coherent verified work.
- Record any uncommitted recovery work accurately.

A subsequent session must resume using:

- `docs/execution/MASTER_EXECUTION_PROMPT.md`
- `docs/execution/EXECUTION_STATE.json`
- `docs/execution/EXECUTION_MANIFEST.json`
- Current Git state.
- Current CI state.
- Outstanding decision register.

Reconcile persisted state against actual repository state.

Never rely exclusively on conversation memory.

Do not request a new detailed implementation prompt from the owner.

If the execution environment cannot automatically launch another session, provide only a concise recovery status and identify the persisted master prompt.

---

## 15. Continuous quality and CI

Preserve all existing accepted tests, security controls and mandatory CI.

Current reported Batch 2B baseline:

- 218 unit/context tests.
- 78 database integration tests.
- 296 total Java tests.
- 16 Compose smoke checks.
- 10,000 Unicode fuzz cases.
- 50 MB ingestion under a 32 MB configured heap.
- Zero reported test failures or skips.
- Existing resolver, provider-egress and database-isolation checks.

Treat these as reported baseline values until independently accepted and reverified.

The prior JaCoCo result of 47.1% is unit-test-only coverage. Do not misrepresent it as full combined coverage.

Expand quality verification to include:

- Backend unit tests.
- Database integration tests.
- API contract tests.
- Migration tests.
- Security tests.
- Authorization tests.
- Frontend unit tests.
- Angular production builds.
- Browser end-to-end tests.
- Accessibility checks.
- Property-based tests.
- Performance tests.
- Evaluation regression tests.
- Recovery tests.
- Dependency vulnerability scanning.
- Static analysis.
- Secret scanning.

Apply approved coverage targets when defined.

Do not invent passing quality thresholds.

Do not remove tests or weaken assertions to achieve green CI.

Changes to superseded assertions must remain traceable to approved behavioral changes.

Preserve `mainprotect`, ruleset ID 9185384.

Preserve the three existing required status-check names:

- Hygiene (BOM and configuration checks)
- Build and test (JDK 21, root reactor)
- Enforcer rejects unsupported JDK (JDK 25)

Add authorized engineering verification without weakening existing controls.

Do not modify rulesets, branch protection, bypass actors, workflow permissions or mandatory check enforcement without explicit owner approval.

---

## 16. Git and pull-request strategy

After the transition gate is satisfied, establish a consolidated remaining-project integration branch.

Suggested branch:

`feature/full-project-autonomous-delivery`

Use coherent checkpoint commits and internal feature branches when necessary.

Do not create a separate PR for every small milestone.

Default to one consolidated draft PR per repository for the authorized delivery scope.

However, preserve mandatory intermediate independent-review and merge gates.

Separate PRs are permitted where required by:

- Security remediation boundaries.
- Mandatory architecture dependencies.
- Database migration safety.
- Release or rollback boundaries.
- Repository dependency ordering.
- Material reviewability concerns.

Where an intermediate merge is required, record the reason and prepare the smallest coherent reviewable package.

Do not create unnecessary documentation-only PRs.

Do not:

- Commit directly to main.
- Force-push protected branches.
- Bypass branch protection.
- Merge PRs.
- Automatically approve your own implementation.
- Conceal failing or pending CI.
- Modify unrelated repositories.

Always preserve the owner's manual merge authority.

---

## 17. Exception-based human intervention

Interrupt the owner only for a material decision or mandatory governance gate.

Examples:

- Material architecture changes.
- Unapproved product scope.
- Unapproved dependency target changes.
- Security exceptions.
- Materially weakened controls.
- Protected or production data access.
- Destructive operations outside disposable fixtures.
- Paid provider calls.
- Financial commitments.
- Unapproved migrations.
- Mandatory acceptance criteria that cannot be met.
- Material baseline divergence.
- Branch-protection or workflow-permission changes.
- Mandatory intermediate independent review or merge.
- Product scope decisions.
- Final acceptance.
- Production deployment.

Do not escalate routine:

- Compilation failures.
- Unit-test failures.
- Integration-test failures.
- Browser-test failures.
- CSS defects.
- Routine refactoring.
- Implementation bugs.
- Retryable CI failures.
- Internal package scheduling decisions.
- Context-window exhaustion.

For each material exception, provide:

- Exception identifier.
- Blocking issue.
- Affected requirements.
- Available alternatives.
- Recommended resolution.
- Risks.
- Whether unrelated implementation can continue.

Group related decisions whenever practical.

Do not repeatedly request approvals already recorded.

---

## 18. Requirements traceability and completion integrity

Maintain complete traceability across:

Requirement → Architecture → Wireframe → Implementation → Test → Evidence → Acceptance.

Preserve all existing findings and acceptance criteria.

Do not silently:

- Delete requirements.
- Reallocate findings.
- Rewrite acceptance criteria.
- Downgrade security requirements.
- Close findings.
- Mark external verification complete.
- Convert a mandatory feature into an optional feature.
- Substitute mock behavior for real implementation.

Maintain distinct statuses:

- NOT_STARTED
- IN_PROGRESS
- IMPLEMENTED
- VERIFIED_AUTOMATED
- BLOCKED
- AWAITING_INDEPENDENT_REVIEW
- AWAITING_HUMAN_ACCEPTANCE
- ACCEPTED
- MERGED
- CONDITIONALLY_CLOSED
- CLOSED

Map these to existing authoritative status conventions where necessary.

The implementation agent may record implementation and automated verification evidence.

Acceptance and closure statuses require their applicable authority.

---

## 19. Final integrated application

Before declaring autonomous implementation complete, prepare a reproducible application environment.

The owner should be able to:

1. Clone the repository.
2. Follow concise prerequisites.
3. Start required infrastructure.
4. Execute migrations explicitly.
5. Start the backend services.
6. Start the Angular application.
7. Sign in using the supported local configuration.
8. Create and manage knowledge bases.
9. Ingest supported documents.
10. Configure authorized models and strategies.
11. Execute RAG queries.
12. Inspect citations and retrieval evidence.
13. Compare retrieval strategies.
14. Generate and manage evaluation datasets.
15. Execute evaluation experiments.
16. Inspect graphs and graph retrieval.
17. Exercise adaptive and agentic RAG workflows.
18. Inspect operational and evaluation dashboards.
19. Review logs, traces and system health.
20. Execute all remaining approved workflows.

Where a capability requires external credentials, live models, separately approved infrastructure or human labels, clearly document the prerequisites and outstanding verification.

Provide reproducible local startup instructions.

Use the simplest approved integrated startup approach.

Do not require the owner to manually assemble undocumented components.

Provide a deterministic demonstration mode using clearly labeled synthetic data where appropriate.

The demonstration mode must not conceal missing implementation.

---

## 20. Final consolidated verification

Execute the full applicable verification suite.

Include:

- All functional requirements.
- All nonfunctional requirements.
- All applicable primary findings.
- All acceptance criteria.
- All approved wireframes.
- Backend and frontend integration.
- API compatibility.
- Authentication and authorization.
- Cross-tenant isolation.
- Database migration safety.
- Recovery.
- Retrieval correctness.
- Generation behavior.
- Evaluation correctness.
- Graph correctness.
- Agent termination and budget controls.
- Security.
- Performance.
- Accessibility.
- Reproducibility.
- Deployment readiness.

Perform complete browser-based user journeys.

Capture actual screen evidence.

Correct routine defects autonomously.

Rerun relevant tests after corrections.

Obtain mandatory green CI on the final exact head.

Do not declare the full product ready if mandatory acceptance conditions are unmet.

Distinguish:

- Engineering implementation complete.
- Automated verification complete.
- External verification outstanding.
- Independent review outstanding.
- Human acceptance outstanding.
- Production deployment unauthorized.

---

## 21. Final deliverables

Provide:

1. Complete integrated AdvancedRAGStudio implementation.
2. All approved production UI screens.
3. Backend services and API contracts.
4. Versioned database migrations.
5. Infrastructure configuration.
6. Automated tests.
7. Security verification.
8. Evaluation and regression infrastructure.
9. Architecture documentation.
10. Reproducible startup and configuration guide.
11. User guide.
12. Operations and recovery runbooks.
13. Requirements traceability.
14. Wireframe implementation matrix.
15. Final acceptance plan.
16. Consolidated implementation evidence.
17. Persistent execution state.
18. Outstanding limitations and external verification register.
19. Consolidated draft PR or justified gated PR sequence.

Do not generate unnecessary duplicate documents.

Use repository documentation as the authoritative delivery source.

---

## 22. Final implementation handoff

At the end of authorized execution, report one consolidated status:

`READY_FOR_FINAL_INDEPENDENT_REVIEW`

or:

`READY_FOR_FINAL_INDEPENDENT_REVIEW_WITH_LIMITATIONS`

or:

`BLOCKED`

The handoff must include:

### A. Executive summary

What has been delivered, what remains outstanding, and whether the complete integrated application can be demonstrated.

### B. Repository baseline

Branches, commits, PR URLs, exact heads and mergeability.

### C. Implementation coverage

All authorized milestones, requirements, findings and capabilities.

### D. UI coverage

All approved wireframes, implemented routes, functional coverage and screenshots.

### E. Verification

Actual test results, performance evidence, security results and CI.

### F. Traceability

Requirements, acceptance criteria and evidence mapping.

### G. Application startup

Exact reproducible local instructions and required configuration.

### H. Limitations

Unmet conditions, external verification, unresolved risks, blocked features and carry-forward obligations.

### I. Independent review package

Focused guidance for the independent reviewer.

### J. Human product acceptance

Consolidated acceptance scenarios for the owner.

Do not accept the product or merge the PR.

Stop before final owner acceptance and protected-branch merge.

---

## 23. Governing principles

Prioritize complete working functionality over repeated documentation and status reporting.

Prioritize approved design and requirements over speculative feature development.

Prioritize reusable architecture over unnecessary complexity.

Prioritize continuous automated verification over repeated manual supervision.

Prioritize autonomous engineering progress over repetitive human approvals.

Preserve security, architecture, evidence integrity and meaningful human control.

Never misrepresent incomplete implementation as a completed product.

The human should not need to generate a new implementation prompt for each milestone.

The human should not need to manually orchestrate routine implementation and testing.

The implementation agent should continue autonomously until the authorized scope is complete or a material governance exception requires intervention.

---

## 24. Immediate action

First, reconcile the current Batch 2B transition state.

Then prepare the consolidated remaining-project execution manifest, dependency graph and outstanding decision register using the authoritative repository artifacts.

Identify all material decisions that can be consolidated into one owner approval package.

Do not repeat already approved decisions.

Do not start M1.4 until the Batch 2B transition gate is satisfied.

Once the transition and consolidated execution authorization are recorded, implement the entire remaining authorized AdvancedRAGStudio project autonomously under this master prompt.

Do not stop at routine milestone boundaries.

**Mission: Deliver a complete, integrated, secure, tested and locally executable AdvancedRAGStudio application based on the approved product design, with minimal human intervention and consolidated final verification.**