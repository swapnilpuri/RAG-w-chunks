# M2 bounded remediation: Angular 20 → 21 → 22 and DR-TAR-01 retirement (Wave 2)

| | |
|---|---|
| Authorization | DR-NG-MIG bounded Angular dependency-remediation package (owner, 2026-12-12). Resumed after the CP-0 escalation under the owner's escalation resolution of 2026-12-12: **D1** revised Angular 21 targets and transitional-checkpoint governance, **D2** `istanbul-lib-instrument` 6.0.3, **D3** confirmations. General M2 work is **not** authorized. |
| Baseline | `main` @ `7d3b6e0c4375887d1d080f85701ae231d5bceedf`, tree `0528ff3e91a6dff92669803923a272a9c095dad7` (owner's merge of PR #17), verified before the first change |
| Branch / PR | `feature/m2-angular-dependency-remediation`, one consolidated **draft** PR |
| Status | Implemented and verified; ready for consolidated independent review. **Not merged; AC-M1.4-03 is not closed by this record** (§10). |
| Evidence | [`evidence/angular-remediation/`](evidence/angular-remediation/) (checksums in `SHA256SUMS.txt`). Local paths are redacted to `<SCRATCH>` and `<USER_HOME>`. |

## 1. CP-0: baseline (re-verified on 2026-12-12, no divergence)

| Item | Result |
|---|---|
| Remote `main` | `7d3b6e0`, tree `0528ff3` (match). No open PRs. No `feature/m2-angular-dependency-remediation` branch existed. |
| Ruleset `mainprotect` 9185384 | Active, 0 bypass actors, deletion, non-fast-forward and pull-request rules, strict required checks: Hygiene (BOM and configuration checks), Build and test (JDK 21, root reactor), Enforcer rejects unsupported JDK (JDK 25). **Not changed.** |
| Owner's checkout | Not touched (untracked `BLOG.md` and knowledgebase files only). All work was done in a separate scratch clone. |
| chat-ui at baseline (Node 24.24.0, npm 11.21.3) | `npm ci --ignore-scripts`: 629 lockfile packages. Build OK, unit 7/7, E2E smoke and axe gate pass, coverage 88.57 % statements. |
| npm gate at baseline | Self-test 40/40. 0 violations, 22 waived, 7 moderate entries. DR-TAR-01 **ACTIVE**. `tar@7.5.24` via `@angular/cli@20.3.43 → pacote@21.5.1 [→ @npmcli/run-script@10.0.4 → node-gyp@12.4.0] → tar`. |

The full preflight (target existence, peers, schematics, graphs of 21.2.20, 21.2.27/21.2.33 and 22.3.x) is in the CP-0 escalation package of 2026-12-12. It led to D1, because no stable Angular CLI 21 removes `tar` (all pin `pacote` 21.5.1), and 21.2.20 adds further High and Critical advisories.

## 2. Dependency targets: approved vs actual

| Dependency | Baseline | CP-1 approved (D1) | CP-1 actual | Final approved | Final actual |
|---|---|---|---|---|---|
| Angular framework (common, compiler, core, forms, platform-browser, router) | 20.3.36 | 21.2.27 | 21.2.27 | 22.3.3 | **22.3.3** |
| `@angular/compiler-cli` | 20.3.36 | 21.2.27 | 21.2.27 | 22.3.3 | **22.3.3** |
| `@angular/cli` | 20.3.43 | 21.2.33 | 21.2.33 | 22.3.1 | **22.3.1** |
| `@angular/build` | 20.3.43 | 21.2.33 | 21.2.33 | 22.3.1 | **22.3.1** |
| TypeScript | 5.9.3 | 5.9.3 | 5.9.3 | 6.0.3 | **6.0.3** |
| zone.js | 0.15.1 | 0.15.1 | 0.15.1 | 0.16.3 | **0.16.3** (0.16.4 exists; not substituted) |
| RxJS | 7.8.2 | 7.8.2 | 7.8.2 | 7.8.2 | **7.8.2** |
| `istanbul-lib-instrument` (new, dev, D2) | – | – | – | 6.0.3 | **6.0.3** (exact) |
| Node.js (CI pin) | 24.13.1 | 24.24.0 | 24.24.0 (local) | 24.24.0 | **24.24.0** |
| `engines.node` (D3) | `^22.12.0 \|\| ^24.0.0` | unchanged | unchanged | `^22.22.3 \|\| ^24.15.0` | **`^22.22.3 \|\| ^24.15.0`** |

Every other direct dependency is unchanged (Jasmine, Karma, Chrome launcher, `karma-coverage`, axe-core 4.14.1, tslib). Exact pins are preserved. No `--force`, `--legacy-peer-deps`, override, prerelease or substitution was used. Each install ran with install scripts disabled and produced no ERESOLVE or EBADENGINE warning.

Peer facts verified from the registry (`evidence/.../cp2-angular22/angular-build-peers.json`): `@angular/build` 22.3.1 needs TypeScript `>=6.0 <6.1` and `karma ^6.4.0`, and declares `istanbul-lib-instrument ^6.0.0` as an **optional peer**.

## 3. Checkpoint commits

| Commit | Checkpoint | Content |
|---|---|---|
| `a8beef9` | **CP-1, non-releasable transitional checkpoint** | `ng update @angular/core@21.2.27 @angular/cli@21.2.33`: `package.json` and `package-lock.json` only |
| `e319fa9` | CP-2 | `ng update @angular/core@22.3.3 @angular/cli@22.3.1`. Schematic edits, D2 pin, zone.js 0.16.3, engines, CI Node pin |
| `460c8d3` | CP-4 | DR-TAR-01 retirement in the gate and the exceptions file |
| (this commit) | CP-3/CP-5 record | This record, its evidence, and the governance updates (§9, §10) |

**Angular 21 checkpoint governance (D1).** `a8beef9` was never a branch head on the remote. It was kept local and pushed only inside the history of the final Angular 22 head, so required CI evaluated only that head. It was not released, published, merged or deployed. The owner's transitional conditions were verified before CP-2 started:

| Condition | Result (`cp1-angular21-transitional/transitional-check.json`, `gate.txt`) |
|---|---|
| Security gate run without modification | Yes: the M1.4 gate and exceptions file, self-test 40/40 |
| Actual failure recorded | **21 violations**, 0 waived, gate exit 1. DR-TAR-01 `NOT_APPLICABLE`, because `pacote` is required by `@angular/cli@21.2.33`, while the approval covers only `@angular/cli@20.3.43`. |
| Only the 21 known `tar` High violations | 21 High, **0 Critical**. Every High/Critical advisory is on `tar`. |
| IDs against the DR-TAR-01 inventory | All 21 are in the approved inventory. The 22nd approved ID, GHSA-p96f-8xj2-g85p, is Moderate and reported as such. |
| Versions and ancestry | One copy, `tar@7.5.24` (dev). Dependents `node-gyp@12.4.0`, `pacote@21.5.1`. Path `@npmcli/run-script@10.0.4 → pacote@21.5.1 → @angular/cli@21.2.33 → (root)#devDependencies`, all `dev: true`; no root production dependency on any of them. The only difference from the approved ancestry is the CLI version. |
| Other High/Critical or material discrepancy | None. The moderate entries changed from 7 to 8 (three `css-what` advisories, not enforced). |
| Engineering checks | `npm ci` and `npm ls` valid, build OK, unit 7/7 (ChromeHeadless), axe self-test rejects the seeded page, E2E smoke and axe gate pass |
| DR-TAR-01 | Not broadened, extended, replaced or modified at CP-1 |

## 4. Official migrations and changed source

Logs: `cp1-angular21-transitional/ng-update.txt` and `cp2-angular22/ng-update.txt`.

- **20 → 21.** The required migrations made no changes: karma default config, `moduleResolution`, `lib`, `BootstrapContext`, the `ApplicationConfig` import, bootstrap options, control flow and `lastSuccessfulNavigation`. Optional migrations were offered and **not** applied: `use-application-builder` and `router-current-navigation`.
- **21 → 22.** The required migrations changed:

| File | Change | Why it is kept |
|---|---|---|
| `src/app/app.config.ts` | `provideHttpClient(withXhr())` | Angular 22 makes `fetch` the default backend; `withXhr()` keeps the current XHR backend (D3). |
| `src/app/app.spec.ts` | `provideHttpClient(withXhr())` in the test bed | Same backend in the test as in the application |
| `src/app/app.ts` | `changeDetection: ChangeDetectionStrategy.Eager` | Keeps the pre-v22 default change detection (D3). No zoneless conversion. |
| `package.json` | `istanbul-lib-instrument` added by `add-istanbul-instrumenter` | Pinned exactly to 6.0.3 (D2); see §5.3 |
| `tsconfig.app.json`, `tsconfig.spec.json` | The schematic suppressed `nullishCoalescingNotNullable` and `optionalChainNotNullable` | **Not kept** (D3). Without it the build and tests report no NG8xxx diagnostic. `strict`, `strictTemplates`, `strictInjectionParameters`, `strictInputAccessModifiers` and `typeCheckHostBindings` are unchanged. |

Optional v22 migrations were offered and **not** applied: `migrate-karma-to-vitest`, `use-application-builder` and `use-library-builder`. Manual changes after the schematics: zone.js 0.16.3 (the schematic does not change it), `engines.node`, and the CI `node-version`. The workflow otherwise changes only in the npm gate step's name and comment (CP-4). No job name, permission, trigger, action pin or required check changed. The REV-B2A-06 dependency-submission job is unchanged.

## 5. Dependency graph and advisories

### 5.1 Before and after

| | Baseline (Angular 20) | CP-1 (Angular 21) | Final (Angular 22) |
|---|---|---|---|
| Lockfile packages | 629 | 644 | 603 (592 dev-only) |
| `tar` | 7.5.24, dev | 7.5.24, dev | **absent** (`npm explain tar`: no match) |
| `pacote`, `@npmcli/run-script`, `node-gyp` | present (CLI 20.3.43) | present (CLI 21.2.33) | **absent** |
| `npm audit` packages (High / Critical / Moderate) | 1 / 0 / 18 | 1 / 0 / 18 | **0 / 0 / 6** |
| Gate | PASS: 0 violations, 22 waived | FAIL: 21 violations (expected, §3) | **PASS: 0 violations, 0 waived, 1 moderate entry** |
| DR-TAR-01 | ACTIVE | NOT_APPLICABLE | RETIREMENT_READY → **RETIRED** |

Full trees: `npm-ls-all.txt` in each checkpoint folder (`npm ls --all` exits 0 for all three). Final package summary: `cp3-cp4-security-and-retirement/final-graph-summary.json`.

### 5.2 The 22 DR-TAR-01 advisories (GitHub Advisory Database, queried 2026-12-12)

All 22 affect only `npm:tar`. None is withdrawn. Twenty-one are High and GHSA-p96f-8xj2-g85p is Medium. Their ranges are `< 8.0.0` (or narrower 7.5.x ranges), except GHSA-7c32-79xj-j3jp, which is `< 8.0.2`. The final lockfile installs no `tar`, so **none of the 22 applies**, and `npm audit` reports none of them. Per-ID ranges: `dr-tar-01-advisories.tsv`.

Remaining advisories in the final graph: **0 Critical, 0 High.** The 6 moderate packages all stem from one advisory: `glob` GHSA-c6wh-w8c3-cv3g (range `<=14.0.5`) through the Karma toolchain, development-only and not enforced (`--audit-level=high` per the M1.4 plan). It is recorded in the residual risks (§11).

### 5.3 D2: `istanbul-lib-instrument` 6.0.3

- **Compatibility.** It is the optional peer of `@angular/build` 22.3.1 (`^6.0.0`). 6.0.3 is the latest, not deprecated, BSD-3-Clause, Node `>=10`. It is development-only (`npm explain` shows it is needed by the root and `@angular/build`). `karma-coverage` keeps its own nested 5.2.1.
- **Security.** No advisory in `npm audit`.
- **Necessity, cold cache.** `ng test --code-coverage` **fails** without the package ("The 'istanbul-lib-instrument' package is required for code coverage but was not found") and passes with it (`test-coverage-without-istanbul.txt`, `test-coverage.txt`). A warm `.angular/cache` hides this, so the check was run cold.
- **Behaviour preserved.** Coverage is identical to the Angular 20 baseline: statements 88.57 % (31/35), branches 56.66 % (17/30), functions 85.71 % (6/7), lines 88.57 % (31/35). The test runner, the tests and CI are unchanged; CI does not run coverage.

## 6. CP-4: DR-TAR-01 retirement

All the retirement conditions of the package hold:

1. The resolved graph has no `tar`, `pacote`, `node-gyp` or `@npmcli/run-script` (§5.1).
2. `npm audit` reports none of the 22 IDs (§5.2).
3. Before retirement, the unchanged gate reported `RETIREMENT_READY` (`cp2-angular22/gate.txt`).
4. No other mandatory advisory violation exists.
5. The historical record is retained: the approved record stays pinned in `APPROVED` in `check-npm-audit.py`, and this record keeps the evidence.
6. `npm-audit-exceptions.json` now has `"exceptions": []` and the entry under `"retired"` (`retired_on` 2026-12-12, evidence).
7. A retired record waives nothing. Replaying the Angular 20 and Angular 21 audits against the live file fails with 21 High `tar` violations each, with state RETIRED (`replay-cp0-retired.txt`, `replay-cp1-retired.txt`).
8. The negative self-tests stay effective. **48/48** (`gate-selftest-48.txt`):
   - the **40 historical cases are unchanged**;
   - their fixture is now the pinned approved record, because the live file no longer has an active entry, and they replay the pre-retirement governance;
   - 8 narrow retirement cases are added.

**Narrow addition: pinned retirement.** `RETIRED = {'DR-TAR-01': '2026-12-12'}` in the script, the counterpart of `APPROVED`:

- A pinned-retired record cannot be re-activated from the data file, not even with its exact approved fields.
- It must stay listed under `"retired"` with the pinned date.

Without this pin, deleting the retired entry and pasting the approved record back would have passed governance. (It would still have waived nothing on the final graph, because the record ends at CLI 22, but re-activation should need a reviewed code change and an owner decision.)

The 8 new cases:

- Pass: the final graph with the live file.
- Fail, with exactly 21 violations: the Angular 20 graph and the Angular 21 graph.
- Fail: a new High advisory on the final graph.
- Fail: re-activating the exact approved record.
- Fail: re-activating it next to the retired entry.
- Fail: dropping the retired entry.
- Fail: another `retired_on`.

**Mutation check:** 6/6 mutants are killed (`cp5-regression/cp5-mutation.txt`).

Unchanged: severity handling (High and Critical fail), the audit command (all dependencies, no production-only audit), the waiver conditions, the lifecycle states and the expiry logic. Nothing was broadened, extended or replaced.

## 7. Engineering verification

### 7.1 Frontend (Node 24.24.0, npm 11.21.3, Chrome 158 headless; Windows scratch clone)

| Check | CP-1 (Angular 21) | Final (Angular 22) |
|---|---|---|
| `npm ci --ignore-scripts` from the committed lockfile | OK | OK |
| `npm ls --all` (dependency and peer graph) | valid | valid |
| Production build | OK | OK; no warnings, no NG8xxx diagnostics; initial bundle 334.92 kB raw / 91.67 kB transfer |
| Unit tests (Karma, ChromeHeadless) | 7/7 | **7/7** |
| E2E chat smoke and axe gate (0 critical), with the seeded negative self-test | pass | **pass** |
| npm advisory gate | FAIL 21 (transitional, §3) | **PASS 0**; then RETIRED with 48/48 self-tests |

The E2E smoke covers the existing chat behaviour against the stubbed `/api/rag/v1` contract (`chat-e2e.json`). The XHR backend is kept (§4).

### 7.2 Backend and infrastructure (CP-5)

The Java sources, POMs, migrations, compose file and scripts other than the npm gate are **byte-identical to `main`** (`git diff 7d3b6e0 -- . ':!chat-ui' ':!scripts/ci/check-npm-audit.py' ':!scripts/ci/npm-audit-exceptions.json' ':!.github'` is empty). They were still re-verified:

| Check | Environment | Result |
|---|---|---|
| Hygiene: BOM (self-test and 482 tracked files), dataset schemas (self-test and data), configuration hardening and compose localhost binding, no workflow secret references, M1.4 AC-trace tool | Scratch git clone | All pass: 0 violations; AC trace 53 records, 60 references, 0 problems |
| Root reactor `clean verify`, offline | `eclipse-temurin:21-jdk`, `--network none`, `git archive` copy without `.env` | BUILD SUCCESS. Unit tests: database-migrations 26, demorag 218, ingestion 138 = **382**, 0 failures, 0 errors, **0 skipped**. Egress guard: 11 denied lookups, all from the deliberate probes (`check-test-evidence.py`). These are the accepted M1.4 counts. |
| JDK 25 negative | `maven:3.9.12-eclipse-temurin-25`, offline | Build fails in Maven Enforcer `RequireJavaVersion` ("Java 21 is the only supported JDK"), before compilation |
| Disposable DB integration lane | `run-db-integration-tests.sh`: internal network, offline runner, random credentials | ITs 43 / 22 / 28 = **93**, 0 skipped. Required suites present. Probes: fixture reachable 1, direct-IP blocked 8/8, DNS blocked 2/2. Only this run's 2 containers and network were removed. |
| Root compose smoke | `compose-smoke-test.sh` (unique project, port and volume; Temurin 21.0.13.1, SHA-256 verified) | **16/16 PASS**, including the refusals of the protected legacy volume and container names (string comparisons only). Only its own container, volume and network were removed. |
| README commands smoke, gitleaks secret scan, Maven OSV advisory gate, dependency-target and duplicate-class self-tests, provider-host blackhole | CI only (Linux runner) | See §7.3 |

### 7.3 Mandatory CI at the exact final head

Required CI ran on the exact final head of the draft PR. The PR body records the run IDs and job results; they are not repeated in this file, because committing them would move the head. The three required checks are Hygiene (BOM and configuration checks), Build and test (JDK 21, root reactor), and Enforcer rejects unsupported JDK (JDK 25). Every frontend and security lane runs inside the required Build-and-test job (M1.4 design), so a failure in any of them fails that required check.

## 8. Preserved controls

- **REV-B2A-06:** the dependency-submission job is unchanged: action `a64327a7…` (v6.0.1), Maven 3.9.12 wrapper with checksum and executable verification, absolute workspace directory, JDK 21, job-scoped `contents: write`, main-only condition, optional.
- **Unchanged:** backend architecture and targets (Java 21, Spring Boot 4.1.3, Spring AI 2.0.3, Camel 4.22.3, Flyway 11.7.2, PostgreSQL 17.12, pgvector 1.0.0), HD-08b targets, API contracts, the servlet-filter security, DR-BUDGET-01 (single demorag instance), the DebugController runtime exclusion and the wireframe dispositions.
- **Not added:** new screens, navigation, zoneless conversion or test-runner replacement.

## 9. G1 closure persistence (independently re-verified on 2026-12-12)

The previous independent review established, and this record persists:

- **REV-B2A-06: CLOSED.**
- **G1: CONDITIONALLY_CLOSED.**
- **M1.4: CONDITIONALLY_ACCEPTED, MERGED AND POST-MERGE VERIFIED.**

The facts below were re-checked against the GitHub API before they were recorded.

| Item | Value |
|---|---|
| PR #16 | Accepted head `a6fcc37ea5dbce11b3b0af2019a799e11d44d387`, merge `41908998f99262598c7932af45bf845d191c2887`, tree `874a8f7c20baad5f5c7244e199ced6a097cd08f6` (identical to the head's tree) |
| PR #17 | Accepted head `d00bf81910deb10576ed775882232e2697147a9b`, merge `7d3b6e0c4375887d1d080f85701ae231d5bceedf`, tree `0528ff3e91a6dff92669803923a272a9c095dad7` (identical to the head's tree) |
| Final G1 workflow | [Run 48936343796, attempt 2](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48936343796/attempts/2): push to `main` at `7d3b6e0`, conclusion success |
| Required jobs | Hygiene **150514591865** success. Build and test **150514591032** success. JDK 25 Enforcer negative **150514619374** success. |
| Dependency submission | [Job 150514590316](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48936343796/job/150514590316) success. Wrapper self-test 21/21. Maven 3.9.12 from the wrapper's own distribution (approved SHA-256), Java 21. Absolute-path `…/mvnw -B com.github.ferstl:depgraph-maven-plugin:4.0.3:graph`, BUILD SUCCESS for all 4 modules. Snapshot for sha `7d3b6e0…` and `refs/heads/main`. Notice: "Snapshot successfully created at 2026-12-12T05:42:23.401Z". **No HTTP status is printed in the log, and none is claimed.** |
| Dependency Graph / Dependabot | The owner enabled both. The successful submission shows that Dependency Graph is operating. **Dependabot alerts: verified enabled on 2026-12-12**: the open-alerts API answers, and GitHub reported alerts on `main` when this branch was pushed. |

The stale "G1 open" and "REV-B2A-06 open" statements are reconciled in `docs/execution/EXECUTION_STATE.json`, `docs/execution/DECISION_REGISTER.md` §G, `docs/execution/plans/DECISION_GATES_REMAINING.md`, `docs/milestones/M1.4/README.md` and `docs/milestones/M1.4/POST_MERGE_REV-B2A-06.md` §7. The historical text is kept.

## 10. Governance dispositions

| Item | Disposition |
|---|---|
| **DR-NG-MIG** | **IMPLEMENTED** at the targets in §2, with D1 (Angular 21 LTS intermediate) and D2. Awaiting independent review, owner acceptance and manual merge. |
| **DR-NG-RESEQ** | Executed as this bounded package before any other M2 work. No other M2 work has started. |
| **DR-TAR-01** | **RETIRED** 2026-12-12 at the verified Angular 22 remediation, before its 2027-03-11 expiry (§6). It was never broadened or extended. On `main` it stays ACTIVE until this PR is merged. |
| **AC-M1.4-03** ("No applicable Critical/High advisories (triage record)") | The evidence now exists: Maven 0 (unchanged, OSV gate in CI), npm 0 High and 0 Critical with no exception, and triage records in this file and M1.4 ADVISORY_TRIAGE.md. **Status stays OPEN**, pending independent review, owner acceptance, manual merge and successful post-merge verification. The register is unchanged. |
| **AC-M1.1-07** | OPEN_NOT_AUTHORIZED (unchanged) |
| **Aggregate AC-M1** | OPEN (unchanged). It also depends on AC-M1.1-07. |
| **DR-M2-ELIG** | **General M2 is not eligible.** This package was its prerequisite remediation. Eligibility can be reconciled only after this PR is accepted, merged and post-merge verified, with AC-M1.4-03 then decided. AC-M1.1-07 and AC-M1 stay OPEN, so eligibility remains an owner decision. No M2 dependency exception exists or was requested. |
| **G1-REG** | **OPEN, carried forward.** The conditional G1 closure does not itself change register statuses. The JSON registers (findings, milestones, acceptance criteria) are unchanged. The basis remains `docs/execution/plans/AC_EVIDENCE_RECONCILIATION_M1.csv`: 53 M1 dispositions, 14 trace-by-ID records and 3 partial gaps. Updating the registers needs a separate authorized register update that changes only criteria with traced evidence. |
| **DR-REV-A-02** | The owner's Wave 2 instruction (§11) lists the DebugController runtime exclusion, through the explicit development profile and the localhost boundary, among the approved architecture to preserve. It is preserved unchanged. REV-A-02 is **not** closed by this record. The physical-removal alternative is not pursued unless the owner decides otherwise. |
| Carry-forwards | All are preserved unchanged: CF-B1-01..09, REV-A-01..06, REV-B1-01..05, REV-B2A-01..06 (REV-B2A-06 now CLOSED, §9), REV-B2B-01..09, REV-B2B-03-R1, REV-G1-01..05, the approved deviations, and the G1 §6.7 allocations (AC-FR-RET-001/002, AC-FR-MDL-002 and AC-FR-QRY-014 → M3.1; AC-FR-QRY-016 → M3.1 implementation and M4.1 benchmark; AC-FR-CHAT-014 and FR-CHAT-010 → M4.1; AC-FR-KB-004 → drop-to-READY disposable DB test in M6.1; XLSX formulas → M6; durable budgets → M3.1; protected legacy acceptance → separate authorization; FR-RET-019 and AC-FR-RET-019 → post-M19). AC-FR-KB-005 golden extraction evidence is unchanged. |
| Specifications | Unchanged: 49 primary findings, 220 FRs, 313 ACs, 33 milestone records, 28 wireframe IDs and 8 navigation sections. |

## 11. Limitations and residual risks

- The local frontend verification ran on Windows (Chrome 158). Linux verification is the CI run at the exact head (§7.3).
- One moderate, development-only advisory remains: `glob` GHSA-c6wh-w8c3-cv3g via Karma. It is not enforced by policy and has no High or Critical impact.
- zone.js 0.16.4 has been published since the targets were approved. 0.16.3 has no advisory and was kept, as approved.
- Karma is deprecated upstream, and Angular 22 offers an optional Vitest migration. Replacing the test runner is out of scope and was not done.
- Until this PR is merged, `main` still runs Angular 20 with DR-TAR-01 ACTIVE (expiry 2027-03-11).
- **Dependabot on `main` (observation, 2026-12-12):** 24 open alerts.
  - 23 are on `chat-ui/package-lock.json` of `main`: 18 of the 22 DR-TAR-01 `tar` IDs (17 High plus the Medium GHSA-p96f-8xj2-g85p; Dependabot does not list GHSA-72fp-85cc-g945, GHSA-9239-v992-p74f, GHSA-9hmx-4f52-v64x or GHSA-xm6h-2993-3ch9) and the `css-what`, `glob` and `minimatch` moderates. They resolve when this branch is merged; the final lockfile has no `tar`, `css-what` or vulnerable `minimatch`.
  - One High is on `scripts/ci/enforcer-fixtures/guava-jre/pom.xml` (`com.google.guava:guava`, GHSA-xxph-c9ww-hj94). That pom is a **deliberate negative fixture**: the enforcer self-test must reject the Guava JRE path (HD-08b). It is never built, deployed or part of the reactor.
  - This finding predates this PR and is outside its scope; the fixture is unchanged. Dismissing the alert as a test fixture (or adding a Dependabot exclusion) is an owner action.

## 12. Protected resources and restrictions

- Not accessed: the protected legacy database, the container `pgvector-db` and the volume `document-streaming-ingestion-service_postgres_data`.
- Only disposable synthetic databases were used.
- No paid or external AI-provider call was made. Nothing was deployed or merged.
- No ruleset, setting or permission was changed. General M2, M3.1 and M3.2 work was not started.

## 13. Evidence index (`evidence/angular-remediation/`)

- `cp0-baseline-angular20/`: the baseline audit and gate (ACTIVE, 22 waived), `npm explain tar`, `npm ls --all`, and baseline coverage.
- `cp1-angular21-transitional/`: the `ng update` log, `npm ci`, `npm ls`, `npm explain tar`, the audit, the gate (21 violations) and its self-test, the transitional check, and build, unit, E2E and axe.
- `cp2-angular22/`: the same as CP-1 for the final graph, plus the `@angular/build` peers, the `istanbul-lib-instrument` metadata, and coverage with and without the package.
- `cp3-cp4-security-and-retirement/`: the 22 advisory ranges, the final graph summary, the gate on the live retired file, the 48/48 self-test, and the replays of the CP-0 and CP-1 audits.
- `cp5-regression/`: hygiene, the offline JDK 21 reactor, the JDK 25 enforcer negative, the DB IT lane (with its evidence check), the compose smoke, and the gate mutation check.
