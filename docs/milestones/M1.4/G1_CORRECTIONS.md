# M1.4 G1 review corrections (REV-G1-01 to REV-G1-05)

| | |
|---|---|
| Review | Consolidated independent G1 review of draft PR #16 at `51f68cafa3ab471abcfda2c1383d6f01508b16e0` |
| Scope | Corrections within the authorized M1.4 scope only. M2 is not started. G1 is not declared. The PR is not merged. No acceptance criterion is closed by this record. |
| Corrected head | The head of draft PR #16 that carries this file. The exact SHA and the exact-head CI run URLs are in the PR handoff. |
| Status | **READY_FOR_FOCUSED_G1_INDEPENDENT_REVERIFICATION** |

## 1. Dispositions

| Finding | Disposition | Summary |
|---|---|---|
| REV-G1-01 API path protection | **Weakness verified on the reviewed head; corrected** | Five alternative path forms reached protected endpoints without a key. Classification now fails closed. 45 embedded-server regression tests, plus probes against the packaged jar in the README smoke. |
| REV-G1-02 DR-TAR-01 enforcement | **Gaps verified; strengthened, not broadened** | The ancestry was incomplete, a root `devDependencies`/`dependencies` entry on `tar` went unseen, development-only status was not checked, and the exceptions file could be broadened without a code change. All four are closed. The gate self-test grew from 11 to 40 cases, each confirmed by mutation. |
| REV-G1-03 Exception retirement | **Gap verified; corrected** | A remediated graph failed with "exception not applicable". It now passes with an explicit `RETIREMENT_READY` status. A `retired` record with evidence is supported, and an expired, ended or retired exception never waives anything. |
| REV-G1-04 Budget limitations | **Two defects corrected; two limitations recorded for an owner decision** | Corrected: the per-key budget could be bypassed through path encoding, and a backward clock step across 00:00 UTC reset both daily budgets. Concurrency is verified. Limitations: restart and multiple instances (§4). Not waived. |
| REV-G1-05 Dependency governance | **Statements corrected** | DR-TAR-01 no longer reads as permitting M2. AC-M1.4-03, AC-M1.1-07 and AC-M1 remain OPEN. The bounded Angular-remediation resequencing is recorded as **pending owner approval** (DR-NG-RESEQ). |

## 2. REV-G1-01: API authentication path protection

### 2.1 Verified weakness

`ApiKeyFilter` classified the raw `HttpServletRequest#getRequestURI()`. Tomcat and Spring MVC route on a decoded path, with path parameters removed. Results through a real embedded Tomcat on the reviewed head (Boot 4.1.3, Tomcat 11). Requests were written byte for byte on a socket, with no key unless stated:

| Request target | Before: no key | Before: with key | After: no key |
|---|---|---|---|
| `/api/rag/v1/ask` | 401 | 200 | 401 |
| `/%61pi/rag/v1/ask` | **200, answered** | 200 | 401 |
| `/api;x=1/rag/v1/ask` | **200, answered** | 200 | 401 |
| `/api;jsessionid=0123/rag/v1/ask` | **200, answered** | 200 | 401 |
| `/%61ctuator/prometheus` | **200, metrics served** | 200 | 401 |
| `/actuator;x=1/prometheus` | **200, metrics served** | 200 | 401 |
| `/rag/%61pi/rag/v1/ask` (context path `/rag`) | **200, answered** | 200 | 401 |
| `/api/rag/v1/%61sk`, `/api/rag;v=1/v1/ask` | 401 | 200, **not charged to the daily budget** | 401; charged |
| `OPTIONS /api/rag/v1/ask` with `Access-Control-Request-Method` and no `Origin` | 200 (`Allow` header only) | – | 401 |
| `/./api/...`, `/x/../api/...`, `//api/...`, `/actuator/health/../prometheus`, `/actuator/health/%2e%2e/prometheus` | 404 (not routed) | 404 | 401 or 404 |
| `/api%2Frag/...`, `/api%5Crag/...`, `.../ask%00` | 400 (rejected by Tomcat) | 400 | 400 |
| Exact probes (`/actuator/health/liveness`, `/api/rag/v1/health`) | 200 | 200 | 200 |

### 2.2 Correction (no new dependency)

- **Fail-closed classification.** An exemption (unprotected path, probe, CORS preflight) is granted only when the raw context path and the raw path are already canonical: no `%`, `;`, `\`, control, space or non-ASCII character, no empty segment other than a trailing slash, and no `.` or `..` segment. A canonical target means the same thing to Tomcat, to Spring MVC and to the filter. Every other target is authenticated and charged to the question budget, whatever it is routed to.
- **Exact probes only.** The exempt probes are `/actuator/health`, `/actuator/health/liveness`, `/actuator/health/readiness` and `/api/rag/v1/health`. Previously everything below `/actuator/health/` was exempt.
- **Preflight by Spring's own definition** (`CorsUtils.isPreFlightRequest`: OPTIONS with `Origin` and `Access-Control-Request-Method`). Spring answers a preflight without invoking a handler. A preflight on a non-canonical target is authenticated.
- **Configured paths.** The protected prefixes follow `spring.mvc.servlet.path` and `management.endpoints.web.base-path`.
- **Management server.** A separate `management.server.port` (a child server that would not carry the filter) is refused at startup. Allowed values are unset, `-1`, or the same port as `server.port`.

Changed: `demorag/.../config/ApiKeyFilter.java` and `SecurityConfig.java`.

### 2.3 Regression tests

| Test | Cases | What it proves |
|---|---|---|
| `ApiPathNormalizationEmbeddedServerTest` (new; embedded Tomcat, raw socket) | 45 | Nested classes `WithoutContextPath` (41), `WithContextPath` (2), `WithDispatcherServletPath` (1) and `DailyQuestionBudget` (1). Every routed alternative form is refused without a key and reaches the controller with one; the positive control shows the refusals are not vacuous. Covers encoded, path-parameter, dot-segment, duplicate-separator, encoded-separator, backslash and NUL forms; actuator forms; context path `/rag` (including `/r%61g`); DispatcherServlet path `/svc`; preflight allowed and disallowed origins; non-preflight OPTIONS; preflight headers on GET; budget charging of alternative forms. |
| `ApiKeyFilterTest` (+8) | 14 | Non-canonical targets always authenticated; exact probes only; real preflight only; non-canonical charged to the budget; context-path handling; configured prefixes; clock step-back; concurrency (16 threads × 25 requests, budget 50, exactly 50 admitted). |
| `SecurityConfigurationTest` (+2) | 7 | Separate management port refused (and absent from the packaged configuration); canonical-form table. |
| `scripts/ci/readme-smoke.sh` (+4 probes) | – | Against the **packaged jar** in CI: `/%61ctuator/prometheus`, `/actuator;x=1/prometheus`, `/%61pi/rag/v1/ask` and `/api;x=1/rag/v1/ask` are 401 without a key (`curl --path-as-is`). |

Accepted tests `ApiKeyProtectionTest`, `ApiRateLimitTest` and `CorsConfiguredOriginsTest` are unchanged and pass.

## 3. REV-G1-02 and REV-G1-03: DR-TAR-01 enforcement and retirement

### 3.1 Gaps found in the reviewed gate

1. Only the direct dependents of `tar` and `node-gyp` were pinned. The dependents of `pacote` and `@npmcli/run-script` were not checked.
2. `dependents()` ignored the root manifest's `devDependencies`, so a direct `tar` entry at the root was invisible.
3. Development-only status (`"dev": true`) was not checked.
4. The 22 IDs were asserted only in the self-test. At run time, any edit to `npm-audit-exceptions.json` broadened the waiver.
5. Retirement: a remediated graph (no `tar`, or CLI 22) reported "exception not applicable" as a **violation**, with zero advisories.

### 3.2 Correction

- **Pinned approved record.** `check-npm-audit.py` holds `APPROVED['DR-TAR-01']`. Every active entry in the exceptions file must equal it field for field: id, approval date, `tar` 7.5.24, expiry 2027-03-11, end at `@angular/cli` major 22, development-only, ancestry, and exactly the 22 advisory IDs. Otherwise the file waives nothing and the gate fails.
- **Complete ancestry**, verified from `chat-ui/package-lock.json` at this head:
  - `tar@7.5.24` ← {`pacote@21.5.1`, `node-gyp@12.4.0`}
  - `node-gyp` ← `@npmcli/run-script@10.0.4` ← `pacote` ← `@angular/cli@20.3.43` ← root `devDependencies` only
  - The root fields count, so an added root `dependencies` or `devDependencies` entry fails.
- **Development-only.** Every package on the ancestry must be `"dev": true`, and the root production `dependencies` must name none of them.
- **Advisory package.** A waived advisory must be reported on `tar`, and its own `name` must be `tar`.
- **Lifecycle.** Each run prints one status per exception and can write it as JSON (`--status-json`; CI prints it). Only ACTIVE waives anything:

  | State | Meaning | Effect |
  |---|---|---|
  | ACTIVE | all conditions hold | the listed advisories are waived |
  | EXPIRED / ENDED | after 2027-03-11 / `@angular/cli` ≥ 22 installed | nothing waived; the 21 High fail |
  | NOT_APPLICABLE | the lockfile differs from the approved version, copy count, ancestry or dev status | nothing waived |
  | RETIREMENT_READY | none of the listed advisories is still reported | **passes**; the log says to move the entry to `retired` with evidence |
  | RETIRED | listed under `retired` with `retired_on` and non-empty `evidence` | never waives; the record is preserved |

The scope did not change: the same 22 IDs, the same version and expiry, and the same two documented paths. The ancestry and the dev-only condition only narrow it.

### 3.3 Evidence

- Self-test: **40/40** cases (was 11), in CI before the live audit. The cases cover:
  - new High and new Critical advisories;
  - an unlisted ID on `tar`, a listed ID on another package, and a mismatched advisory package name;
  - another `tar` version, a second copy, a third dependent;
  - a root dev or production dependency on `tar`, a root production `pacote`;
  - other requirers of `pacote`, `node-gyp` or `@npmcli/run-script`;
  - `@angular/cli` in production, or another CLI version;
  - `tar` or `pacote` not development-only;
  - a 23rd, missing or duplicated ID in the file, a later expiry, another version, a widened ancestry, a dropped dev-only or Angular 22 condition, an unapproved exception ID;
  - expiry, and the Angular 22 end while still vulnerable;
  - remediated graphs (CLI 22 without `tar`; after expiry; `tar` 8.0.2 on CLI 20) passing as RETIREMENT_READY;
  - a retired record passing on the remediated graph and never waiving the vulnerable one;
  - a retired record without evidence; an exception both active and retired.
- Mutation check: removing any one of the dev-only check, the root `devDependencies` scan, governance, the retirement rule, the advisory-name check or the expiry check fails 1 to 11 cases.
- Real data (lockfile at this head, `npm audit --json` of 2026-12-11): `STATUS DR-TAR-01: ACTIVE`, 0 violations, 22 waived, 7 moderate reported. With `--today 2027-03-12`: 21 violations.

Changed: `scripts/ci/check-npm-audit.py`, `scripts/ci/npm-audit-exceptions.json` (adds `dev_only`, the full ancestry and an empty `retired` list), and the npm gate step in `.github/workflows/maven.yml` (adds `--status-json` and prints it; no job, permission or trigger change).

## 4. REV-G1-04: API and provider daily budgets

| Aspect | Per-key question budget (`ApiKeyFilter`, `rag.security.daily-call-budget`) | Provider budget (`ProviderGateway`, `rag.provider.daily-call-budget`) | Status |
|---|---|---|---|
| Concurrent requests | Synchronized per-key window. 16 × 25 requests, budget 50: exactly 50 admitted. | Synchronized charge before admission. 16 × 10 calls, budget 40: exactly 40 provider attempts, 120 refused. | Verified (new tests) |
| UTC-day rollover | Resets at 00:00 UTC (existing test); `Retry-After` until midnight | Resets at 00:00 UTC (existing test) | Verified |
| Clock stepping back across midnight | **Defect:** reopened a fresh budget | **Same defect** | **Corrected:** windows only move forward (tests in `ApiKeyFilterTest`, `CloudProviderGateTest`) |
| Path-encoding bypass | **Defect:** `/api/rag/v1/%61sk` was answered and not charged | n/a (charged per provider call) | **Corrected** (§2) |
| Restart | Counters are in memory and start at zero | Same | **Limitation, not corrected** |
| Multiple instances | Each instance counts separately (effective limit N × budget) | Same | **Limitation, not corrected** |

**Requirements reconciliation.**
- AC-M1.4-02 requires 401 when unauthenticated and 429 on the rate limit. It is evidenced, and its disposition is unchanged.
- HD-11a and the M1 corrective plan (C1.4-b) require a per-key "daily call budget counter". The provider budget is the FR-MDL-013 budget control.
- No approved criterion requires durability across restarts or enforcement across instances. The milestone is defined as `db_migration: None`, single instance on a loopback listener.
- A durable counter needs a new table, which means a new migration outside M1.4. A distributed counter needs shared infrastructure. **Neither was introduced.**

**Exact limitation.**
- A restart restores the full daily budgets.
- Running more than one demorag instance multiplies them.
- Nothing prevents a second instance from starting. The README now says so, and tells operators to run a single instance.
- Cloud provider calls remain disabled by default (FR-MDL-013), which bounds the cost exposure.

**Affected:** HD-11a (daily call budget), the FR-MDL-013 provider budget control as implemented, and the SEC-001 cost-guard intent. AC-M1.4-02 itself is not affected.

**Owner decision required (DR-BUDGET-01).** *Decided 2026-12-11 (post-merge): option (a), interim single-instance budgets, with durable and distributed budgets allocated to M3.1. See §9.* Choose one:
- (a) Accept process-local budgets for the interim boundary. Carry forward "one demorag instance" as a deployment constraint for Compose and any Helm chart. Allocate durable and distributed budgets to M3.1 (FR-MDL-014 budgets) or M18 (NFR-SCL, production hardening).
- (b) Require durable counters now, as a bounded follow-up with an approved migration.
- (c) Something else.

This record does not waive the requirement.

## 5. REV-G1-05: dependency governance statements

| Location | Before | Now |
|---|---|---|
| `M1.4/README.md` §8.1 option (a) | "accept G1 with AC-M1.4-03 OPEN … under DR-TAR-01, **and let M2 proceed**" | DR-TAR-01 does not permit M2. G1 acceptance and M2 dependency eligibility are separate owner decisions (DR-M2-ELIG). The resequencing is pending owner approval. |
| `docs/execution/DECISION_REGISTER.md` | "No risk exception is approved (DR-TAR-01 is open)" (stale v0.5 wording) | Marked historical. Current: DR-TAR-01 approved 2026-12-11 as a bounded risk acceptance; AC-M1.4-03 OPEN; does not satisfy the criterion; does not authorize M2. New pending decisions: DR-M2-ELIG, DR-NG-RESEQ, DR-BUDGET-01, DR-KB-PROV. |
| `docs/execution/plans/DECISION_GATES_REMAINING.md` | DR-TAR-01 as an open option | Status recorded as approved (bounded), with the new pending decisions |
| `docs/execution/EXECUTION_STATE.json` | "Wave 2 (M2) starts only after G1 acceptance and merge" | Wave 2 also needs the owner's M2 dependency-eligibility decision with AC-M1.4-03, AC-M1.1-07 and AC-M1 OPEN. No M2 dependency exception is authorized. |
| `docs/execution/MASTER_EXECUTION_PROMPT.md` line 20 | "AC-M1.4-03 passes at G1 only if the owner approves DR-TAR-01" | **Not edited** (the owner's persisted prompt). It is superseded by the activation authorization §7 and the v0.5.1 overlay ("risk exception approval does not satisfy this acceptance criterion"); recorded here. |

**DR-NG-RESEQ (proposed, PENDING OWNER APPROVAL, not started).** *Approved 2026-12-11, subject to approval of the exact DR-NG-MIG targets; still not started. See §9.*
- **Proposal.** A bounded Angular remediation package, run before any other M2 work. Its only aim is to remove the `tar` path by moving `@angular/cli`/`@angular/build` to a major version without `tar` (22.x), and so close AC-M1.4-03 by verified remediation.
- **Steps.** The exact 20 → 21 → 22 targets, Node and TypeScript versions need DR-NG-MIG approval first. After a verified remediation, DR-TAR-01 would move to `retired` (§3.2).
- **Not done.** No target was chosen and no dependency was changed. Under authorization §7, the agent does not resequence the Angular migration on its own.

## 6. Evidence reconciliation (§3 of the review)

### 6.1 The 53 M1 dispositions are preserved

- `AC_RECONCILIATION_M1.csv` is byte-identical to the reviewed head (git blob `0a435e393d14f7a50d120ae9773bd3455aa5f306` at both heads). No disposition was changed.
- AC-M1, AC-M1.1-07 and AC-M1.4-03 remain OPEN. Partial criteria are not marked satisfied.
- REV-G1 supplements the AC-M1.4-02 evidence: `ApiKeyFilterTest` is now 14 tests (the CSV cites 6, its count at the reviewed head), and there is the new `ApiPathNormalizationEmbeddedServerTest` (45). The CSV's citations remain true as lower bounds.

**Mechanical trace check (new, docs-only tool).** `py -3 -I docs/milestones/M1.4/tools/check_ac_trace.py .` checks every test class, method and count, and every script path, that the CSV cites.
- Result: **53 records, 60 references, 0 missing.**
- Negative controls fail as required: a renamed class, a renamed method, an inflated count and a missing script are each reported.

### 6.2 The 14 trace-by-ID records

These are the rows whose activation status was `EVIDENCE_NOT_TRACED_BY_AC_ID_TRACE_AT_G1`. Every cited test resolves (§6.1).

| Record | M1.4 disposition | Remaining gap |
|---|---|---|
| AC-FR-KB-004 | TRACED_COMPOSITE | No single drop-to-READY database test |
| AC-FR-KB-010, KB-011, KB-016, KB-020 | TRACED | – |
| AC-FR-CHK-002, CHK-013 | TRACED | – |
| AC-FR-EMB-006 | TRACED | – |
| AC-FR-RET-001, RET-002 | TRACED_WITH_DEVIATION | No strategy registry; ids `basic-v1`/`enhanced-v1` |
| AC-FR-QRY-014 | PARTIAL_EVIDENCE_GAP_REMAINS | Near-duplicate filtering not implemented |
| AC-FR-MDL-002 | TRACED_WITH_DEVIATION | No recorded-response replay tests |
| AC-FR-CHAT-015 | TRACED | – |
| AC-FR-SYN-001 | TRACED | – |

Totals: 9 traced, 3 traced with deviation, 1 composite, 1 partial (unchanged).

### 6.3 Golden extraction (AC-FR-KB-005)

The criterion requires at least 2 fixtures per format, and that no extracted text starts with U+FEFF. `GoldenExtractionTest` (3 tests, all passing) covers it:
- `atLeastTwoGoldenFixturesPerSupportedFormat`: exactly 2 fixtures each for txt, md, pdf, docx and xlsx, with one expected file per input.
- `everyGoldenInputExtractsExactlyToItsExpectedText`: byte-exact comparison.
- `aTextInputWithAByteOrderMarkExtractsLikeTheSameInputWithout`.

Provenance: the binary fixtures are project-authored synthetic content, written by the in-repo `GoldenFixtureGenerator` (POI/PDFBox). `OoxmlWriteReadRegressionTest` (3 tests) checks write→read with the HD-08b POI.

Fixture git blobs at this head (`document-streaming-ingestion-service/src/test/resources/golden/inputs/`):

| Fixture | Blob |
|---|---|
| `crlf-unicode.txt` | `5bf99fed` |
| `plain-ascii.txt` | `4a8cf109` |
| `headings-lists.md` | `b7fc440c` |
| `table-code.md` | `f26890b6` |
| `single-page.pdf` | `3352f23d` |
| `two-pages.pdf` | `3650293f` |
| `paragraphs.docx` | `86bb7123` |
| `table.docx` | `2310fe02` |
| `one-sheet.xlsx` | `69b32f20` |
| `two-sheets-numbers.xlsx` | `68f61890` |

Disposition: EVIDENCE_RECORDED_PENDING_G1 (unchanged).

### 6.4 Superseded Angular assertions (SA-M1.4-04/05)

- The baseline spec (`8ddadb7:chat-ui/src/app/app.spec.ts`) had 2 tests: `should create the app` and `should render title`, which expected `Hello, chat-ui`.
- The baseline component already rendered `Chat Interface` (`8ddadb7:chat-ui/src/app/app.ts` line 15: `signal('Chat Interface')`), so the title assertion could never pass. Both tests also failed for lack of an HttpClient provider.
- Now both tests are kept with the same names and their assertions. The title assertion expects the rendered `Chat Interface`, and the spec provides `provideHttpClient()` and `provideHttpClientTesting()` with `verify()`. 5 tests were added: 7/7 pass.
- No test was deleted or skipped. Nothing in chat-ui changed in this correction.

### 6.5 Ingestion safety (AC-FR-KB-021)

`IngestionSafetyLimitsTest`: 8 tests, all passing. Every refusal happens before parsing, with a non-retryable reason code:

| Test | Reason code |
|---|---|
| Oversize | `FILE_TOO_LARGE` |
| Compression-ratio bomb | `DECOMPRESSION_LIMIT_EXCEEDED` |
| Expanded size | `DECOMPRESSION_LIMIT_EXCEEDED` |
| Entry count | `DECOMPRESSION_LIMIT_EXCEEDED` |
| POI's own zip-bomb guard | `DECOMPRESSION_LIMIT_EXCEEDED` |
| Mislabelled content: PDF, XLSX, DOCX, ZIP, OLE2 and plain ZIP across 8 type pairs | `CONTENT_TYPE_MISMATCH` |
| PDF page limit | `DOCUMENT_LIMIT_EXCEEDED` |
| Positive control | Ordinary files of every type are still ingested |

Unchanged in this correction.

### 6.6 Dependency enforcement

- **Maven.** Unchanged: Enforcer exact targets and duplicate classes (3 seeded fixtures), OSV gate (288 coordinates, 0 advisories; self-test and seeded `commons-compress:1.20`).
- **npm.** §3.

### 6.7 Proposed remaining-work allocations (APPROVED 2026-12-11, see §9; dispositions unchanged)

| Gap | Proposed allocation | Basis in the register |
|---|---|---|
| AC-FR-RET-001/002: strategy registry, versioned ids | M3.1 | M3.1 scope: "Strategy registry with versioned configs (FR-RET-020)" |
| AC-FR-MDL-002: recorded-response contract tests | M3.1 | M3.1 minimal model/prompt registry (FR-MDL-008..011); no live calls |
| AC-FR-QRY-016: 100% of benchmark queries, real tokenizer | M3.1 (baseline runner, FR-MDL-014 budgets), measured in M4.1 | AC-M3.1-01/06, AC-M4.1-02 |
| AC-FR-CHAT-014: abstention accuracy on an unanswerable set | M4.1, on the approved synthetic set under HD-16 | M4.1 deterministic evaluation; M5 dataset approval |
| AC-FR-QRY-014: near-duplicate threshold | M3.1, with the threshold approved at G2 | M3.1 context and citation work |
| AC-FR-KB-004: single drop-to-READY DB test | Accept the composite, or a bounded test-only follow-up in the disposable DB lane | – |
| AC-M1.4-03 | DR-NG-RESEQ / DR-NG-MIG (§5) | Authorization §7–8 |
| AC-M1.1-07 | Separate owner authorization (unchanged) | – |
| Durable or distributed budgets | DR-BUDGET-01 (§4) | M3.1 FR-MDL-014; M18 NFR-SCL |

### 6.8 Provenance of `AppF_CreditRiskAssessment.docx` and `Applications.xlsx`

Both files are in `document-streaming-ingestion-service/knowledgebase/`. They were inspected read-only. **No redistribution right is assumed.**

| | `AppF_CreditRiskAssessment.docx` | `Applications.xlsx` |
|---|---|---|
| Git blob / SHA-256 | `8e0d45ff` / `4ee9ec90…f238` (37,036 bytes) | `1602d7c9` / `54047c8a…70d6` (6,100 bytes) |
| History | Added in `cea16d1` (2025-10-23); changed in `2fe0ec1` (2026-08-23); both by the repository owner's account | Added in `cea16d1` (2025-10-23) by the repository owner's account |
| Document properties | `dc:creator` `python-docx`, `dc:description` "generated by python-docx". The 2013-12-23 timestamps and "Microsoft Macintosh Word 14.0" come from python-docx's default template. | `dc:creator` `openpyxl`, created 2025-10-02T04:24:34Z, "Microsoft Excel" app properties written by openpyxl |
| Content | About 700 characters: a short functional/technical description of a fictional application "AppF – Credit Risk Assessment" | A table of the fictional applications AppA–AppG (business and technical functionality, issue resolution) |
| Rights markers | No ©, copyright, licence, "confidential", "proprietary", URL or company name found in the text or metadata | Same |
| Generator in the repository | None, in any commit | None, in any commit |

**What this shows.** The evidence is consistent with programmatic generation by the repository owner using python-docx and openpyxl, with content of the same synthetic kind as the other AppA–AppG knowledgebase files. It does not establish authorship, source material or redistribution rights.

**Owner decision (DR-KB-PROV), unchanged from README §8.5.** Confirm provenance and rights, or untrack the files as under HD-03 (no history rewrite). *Decided 2026-12-11: the owner confirmed synthetic provenance and redistribution rights for both files. See §9.*

## 7. Verification

| Lane | Reviewed head | Corrected head |
|---|---|---|
| Unit (migrations / demorag / ingestion); offline JDK 21 container, `--network none`, no `.env` | 26 / 161 / 138 = 325 | **26 / 218 / 138 = 382**, 0 failures, 0 skipped. The egress guard reported 11 denied lookups, all from deliberate probes. |
| DB integration (disposable PG17 + pgvector, internal network) | 43 / 22 / 28 = 93 | **43 / 22 / 28 = 93**, 0 skipped, all required suites present; probes: fixture reachable 1, direct-IP blocked 8/8, DNS blocked 2/2; disposable resources removed |
| npm gate self-test | 11/11 | **40/40** |
| AC trace check | – | 53 records, 60 references, 0 missing; 4 negative controls fail |
| Angular, E2E plus axe, Maven gate, Enforcer, compose smoke | as recorded | Unchanged code; re-run by mandatory CI |

- No test was deleted, skipped or weakened.
- The three required checks, OS-level network isolation, branch protection and workflow permissions are unchanged.

## 8. Protected resources; Wave 2

- Not accessed: the legacy database, the container `pgvector-db` and the volume `document-streaming-ingestion-service_postgres_data`. Only disposable, labelled Docker resources were used.
- No external AI-provider call, paid call, model training or inference, or deployment.
- **Wave 2 has not started.** There is no M2 change on the branch, no Angular target change and no new dependency. `chat-ui/package.json` and `package-lock.json` are unchanged from the reviewed head.

## 9. Owner decisions after the merge (2026-12-11)

PR #16 was merged by the owner as `4190899` (accepted head `a6fcc37`). The owner's decisions on §4, §5, §6.7 and §6.8, the wireframe dispositions and the servlet-filter deviation are recorded in [POST_MERGE_REV-B2A-06.md](POST_MERGE_REV-B2A-06.md) §5 and in `docs/execution/DECISION_REGISTER.md` §F. AC-M1.4-03, AC-M1.1-07, AC-M1 and the partial criteria remain OPEN. G1 is not declared closed.
