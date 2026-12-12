# M1.4 post-merge correction: REV-B2A-06 (Maven Wrapper discovery) and the owner acceptance record

| | |
|---|---|
| Baseline | `main` @ `41908998f99262598c7932af45bf845d191c2887` (tree `874a8f7c20baad5f5c7244e199ced6a097cd08f6`), the owner's manual merge of PR #16. Accepted implementation head `a6fcc37ea5dbce11b3b0af2019a799e11d44d387`. |
| Post-merge CI | [run 48924124188](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48924124188): the 3 required checks passed. Ruleset 9185384 is active (strict, 0 bypass actors). The optional job "Dependency graph submission (main only, optional)" [failed](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48924124188/job/150473109579). |
| Scope | Wrapper executable discovery in the dependency-submission job, and the owner decisions in §5. No production code, dependency target, permission, condition, ruleset or branch-protection change. |
| Status | **2026-12-12: REV-B2A-06 CLOSED and G1 CONDITIONALLY_CLOSED (§7).** *Historical:* **REV-B2A-06 OPEN.** The correction is ready for review. The finding closes only after a run on `main` submits a snapshot (§4.3). **G1 is not declared closed.** |

## 1. Failure (raw log of job 150473109579)

```
##[group]Run advanced-security/maven-dependency-submission-action@a64327a7329c9939cf675e458452febe1894a70c
with:
  directory: .
  ignore-maven-wrapper: false
##[warning]Error encountered executing maven: Unable to locate executable file: mvnw. Please verify either the file
path exists or the file can be found within a directory specified by the PATH environment variable. Also check the
file mode to verify the file is executable.
##[error]Failed to generate a dependency snapshot ... Failed to successfully generate dependency results with Maven, exit code: -1
```

The checkout, JDK 21 setup and the job's `contents: write` permission worked. The failure happened before Maven started, so no snapshot was generated or submitted.

## 2. Root cause (upstream source at the pinned SHA)

The action source was read at `a64327a7329c9939cf675e458452febe1894a70c` (`src/maven-runner.ts`, and the bundled `@actions/exec`/`@actions/io` in `dist/index.js`).

1. `resolveMavenExecutable(directory)` returns `path.join(directory, "mvnw")` if `fileExists()` finds that file. Otherwise it returns `mvn` from PATH.
2. With `directory: .`, `path.join(".", "mvnw")` is the **bare name** `mvnw`. `fileExists("mvnw")` is true relative to the process directory (the workspace), so the wrapper is selected.
3. `@actions/exec` makes a tool path absolute only if it contains a path separator. A bare name goes to `io.which()`, which searches **PATH only**: the toolkit deliberately does not search the current directory. The workspace is not on PATH, so the lookup fails ("Unable to locate executable file: mvnw").

The wrapper itself was fine: git mode `100755`, and `.mvn/wrapper/maven-wrapper.properties` pins the only-script Maven 3.9.12 distribution with its SHA-256.

## 3. Correction

| Change | Detail |
|---|---|
| `directory: ${{ github.workspace }}` | This is the action's own default input. `path.join(<absolute workspace>, "mvnw")` is a rooted path, which `io.which()` checks directly for existence and execute permission. The manifest paths are still repository-relative, because the action computes them against `GITHUB_WORKSPACE`. |
| New step "Verify the root Maven Wrapper (REV-B2A-06)" | Runs `scripts/ci/verify-maven-wrapper.sh --self-test`, then the script on `$GITHUB_WORKSPACE`. The script requires: `mvnw` is a regular, executable file; exactly one `distributionUrl`, the approved 3.9.12 URL; exactly one `distributionSha256Sum`, the approved value; `distributionType=only-script`; `mvnw --version` reports Apache Maven 3.9.12, with Maven home in the wrapper's own `wrapper/dists/apache-maven-3.9.12/<hash>` directory (so not a system Maven), on Java 21. |

**Alternative considered and not used: adding the repository root to `GITHUB_PATH`.** It would also fix the lookup, since `io.which("mvnw")` would then find it on PATH. But it would put every executable at the repository root on PATH for all later steps of the job, and it relies on PATH order rather than on an exact path. The absolute directory fixes the cause with a narrower effect.

**Preserved, unchanged:** the action SHA `a64327a7329c9939cf675e458452febe1894a70c` (v6.0.1), Maven Wrapper 3.3.4 with Maven 3.9.12 and its SHA-256, JDK 21 (`actions/setup-java` pin), `permissions: contents: write` on this job only, `if: github.event_name == 'push' && github.ref == 'refs/heads/main'`, `needs: build-jdk21`, `continue-on-error: true`, `ignore-maven-wrapper` (default `false`), and every other job, required check and security control. No system Maven is used. The hosted runner has one on PATH, but the action uses it only when no wrapper is found, and the verification step fails if the version check runs anything but the wrapper's distribution. Failure is not suppressed: if the verification fails, the submission step does not run and the job is red. The job stays optional, as before.

## 4. Verification

### 4.1 Local reproduction with the pinned action (disposable container)

- **Setup.** The unmodified action at the pinned SHA ran with Node 24.24.0 (tarball SHA-256 checked against nodejs.org `SHASUMS256.txt`) in a disposable `eclipse-temurin:21-jdk` container.
  - The container has **no system `mvn`**.
  - The repository was supplied as `git archive` copies with `core.autocrlf=false` (LF, as on the runner).
  - `GITHUB_API_URL=http://127.0.0.1:9` (unreachable) and a dummy token, so **nothing was submitted to GitHub**.
  - Network access was used only for Maven Central (the wrapper distribution and the plugins) and Ubuntu packages (`unzip`, `xz-utils`).
  - The container was labelled and removed (`--rm`).

| Case | Input | Result |
|---|---|---|
| A: negative control | merged `main` 4190899, `directory: .` | Same failure as CI: `Unable to locate executable file: mvnw`, exit code -1 |
| C: negative control | correction, `mvnw` mode 644 | The verification fails ("…/mvnw is missing or not executable"). The action alone also refuses the rooted path. |
| B: correction | correction, `directory: <absolute workspace>` | The verification passes (output below). The action runs `[command]/wb/mvnw -B com.github.ferstl:depgraph-maven-plugin:4.0.3:graph …`: BUILD SUCCESS. It writes 4 depgraph files and **generates the snapshot**. Submission then fails only at the deliberately unreachable API URL ("bad port"). |

Verification output (case B):

```
Static checks passed: /wb/mvnw is executable and pins Maven 3.9.12 (SHA-256 305773a68d6ddfd413df58c82b3f8050e89778e777f3a745c8e5b8cbea4018ef).
Apache Maven 3.9.12 (848fbb4bf2d427b72bdb2471c22fced7ebd9a7a1)
Maven home: /root/.m2/wrapper/dists/apache-maven-3.9.12/6068d197
Java version: 21.0.13.1, vendor: Eclipse Adoptium, runtime: /opt/java/openjdk
```

Generated snapshot (case B; sha `4190899…`, ref `refs/heads/main`, detector `maven-dependency-submission-action`):

| Manifest | Source location | Resolved packages | Direct |
|---|---|---|---|
| database-migrations | `database-migrations/pom.xml` | 20 | 5 |
| demorag | `demorag/pom.xml` | 189 | 22 |
| document-streaming-ingestion-service | `document-streaming-ingestion-service/pom.xml` | 228 | 27 |
| rag-parent (aggregator) | `pom.xml` | 0 | 0 |

The aggregator's empty graph no longer stops the run (the original v2.0.0 failure).

Observation, no action taken: the snapshot reports detector version `6.0.0`, read from the action's `package.json`, although the pinned commit is the v6.0.1 tag.

### 4.2 Verification script self-test and mutation check

- Self-test: **21/21**, run in the container and on every run of the job. It includes positive controls (approved fixture, CRLF fixture, absolute-root control) and negative cases: relative root, missing `mvnw`, `mvnw` as a directory, not executable, missing properties, 3.9.11, other SHA-256, missing SHA-256, other `distributionType`, a second URL, a second SHA-256, version-output variants (3.9.11, 3.9.120, system Maven home, Java 17, Java 210, empty).
- **13 of 13** mutations of the script (each check removed in turn) make the self-test fail.

### 4.3 What only `main` can verify

The job runs only on pushes to `main`. This PR's CI runs the 3 required checks. The new step and the submission run only after an owner merge. **REV-B2A-06 can be closed only when** the post-merge run shows all of the following:
- the verification step passed;
- the action ran the workspace `mvnw`;
- a snapshot was submitted successfully (HTTP 201 from the dependency-submission API);
- the job succeeded.

Until then it stays OPEN. This record does not represent an unsubmitted snapshot as successful.

## 5. Consolidated owner acceptance record (2026-12-11)

Recorded from the owner's post-merge instruction. These are owner decisions, persisted here and in `docs/execution/DECISION_REGISTER.md` §F. **G1 is not declared closed.**

| # | Decision | Recorded as |
|---|---|---|
| 1 | **M1.4 conditionally accepted** at its reviewed exact head `a6fcc37ea5dbce11b3b0af2019a799e11d44d387` (merged as `4190899`, tree `874a8f7`) | M1.4 CONDITIONALLY_ACCEPTED |
| 2 | **DR-NG-RESEQ approved**: the bounded Angular-remediation resequencing, **subject to approval of the exact migration targets** (DR-NG-MIG). | Approved with a condition. No target is chosen and no Angular dependency is changed. The package does not start until DR-NG-MIG is approved. |
| 3 | **DR-BUDGET-01: interim single-instance budgets accepted** (G1_CORRECTIONS §4 option (a)). Process-local per-key and provider daily budgets; the single demorag instance is a deployment constraint for Compose and any Helm chart. | Accepted (interim) |
| 4 | **Durable and distributed budgets allocated to M3.1.** | Allocated to M3.1 (not M18) |
| 5 | **All remaining-work allocations from the G1 review approved** (G1_CORRECTIONS §6.7): AC-FR-RET-001/002, AC-FR-MDL-002, AC-FR-QRY-014 and AC-FR-QRY-016 to M3.1 (QRY-016 measured in M4.1); AC-FR-CHAT-014 to M4.1; AC-M1.4-03 via DR-NG-RESEQ/DR-NG-MIG; AC-M1.1-07 by separate owner authorization; budgets per row 4. | Approved. The criteria stay OPEN or PARTIAL until their evidence exists. **For clarification:** the AC-FR-KB-004 row offers two alternatives ("accept the composite" or "a bounded test-only follow-up in the disposable DB lane"). This record does not choose between them. |
| 6 | **DR-KB-PROV**: the owner confirmed the synthetic provenance and the redistribution rights of `document-streaming-ingestion-service/knowledgebase/AppF_CreditRiskAssessment.docx` and `.../Applications.xlsx`. | Confirmed. Both stay tracked. HD-03 untracking does not apply to them. |
| 7 | **Wireframe dispositions**: all six reassessed dispositions (WF-006, WF-007, WF-008, WF-011, WF-019, WF-022) and the **eight navigation sections** of the v1.0 prototype approved. | Approved. `docs/design/wireframes.json` already holds these values, so no data change was needed; the register header is updated. |
| 8 | **Interim servlet-filter security architecture** accepted (M1.4 README §3 item 1, `ApiKeyFilter`) as the interim boundary until OIDC/Keycloak in M3.2. | Accepted (interim) |
| 9 | **Obligations preserved**: Dependabot alert enablement (owner action, still to be verified) and the dependency-submission obligation (REV-B2A-06, this record). | Preserved, OPEN |

**Still OPEN, not changed by this record:**
- **AC-M1.4-03**: DR-TAR-01 is a bounded risk acceptance and does not satisfy the criterion.
- **AC-M1.1-07**.
- The aggregate **AC-M1**.
- Every other partial acceptance criterion.
- REV-B2A-06.
- DR-M2-ELIG (M2 dependency eligibility, not decided).
- DR-NG-MIG (exact Angular targets).
- DR-REV-A-02.
- G1-REG (register status updates).

The JSON registers (findings, milestones, acceptance criteria) are unchanged.

## 6. Protected resources

- Not accessed: the legacy database, the container `pgvector-db` and the volume `document-streaming-ingestion-service_postgres_data`.
- No paid or AI-provider call was made.
- Nothing was submitted to the GitHub dependency-submission API from outside CI.
- No repository setting, ruleset or permission was changed.

## 7. Closure (2026-12-12)

PR #17 was merged manually by the owner as `7d3b6e0c4375887d1d080f85701ae231d5bceedf` (tree `0528ff3e91a6dff92669803923a272a9c095dad7`, identical to the accepted head `d00bf81910deb10576ed775882232e2697147a9b`). The previous independent review verified the post-merge run, and the owner recorded the outcome. The facts below were re-checked against the GitHub API and the raw job log on 2026-12-12.

| Item | Result |
|---|---|
| Run | [48936343796, attempt 2](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48936343796/attempts/2): push to `main` at `7d3b6e0`, success |
| Required jobs | Hygiene 150514591865, Build and test 150514591032, JDK 25 Enforcer negative 150514619374: all success |
| Dependency submission | [Job 150514590316](https://github.com/swapnilpuri/RAG-w-chunks/actions/runs/48936343796/job/150514590316): success. "Verify the root Maven Wrapper": self-test 21/21, Maven 3.9.12 from the wrapper's own distribution with the approved SHA-256, Java 21. The action ran `/home/runner/work/RAG-w-chunks/RAG-w-chunks/mvnw` by absolute path; depgraph BUILD SUCCESS for all 4 modules. The snapshot has sha `7d3b6e0…` and ref `refs/heads/main`, with the notice "Snapshot successfully created at 2026-12-12T05:42:23.401Z". |

**Against the §4.3 closure conditions:**

- The verification step passed.
- The workspace `mvnw` ran.
- The job succeeded.
- The action reported that the snapshot was created successfully. The numeric HTTP status (§4.3 anticipated 201) is **not printed** in the log, and it is not claimed here.

The owner accepted this evidence.

**Decisions:**

- **REV-B2A-06: CLOSED.**
- **G1: CONDITIONALLY_CLOSED.**
- **M1.4: CONDITIONALLY_ACCEPTED, MERGED AND POST-MERGE VERIFIED.**

The owner enabled Dependency Graph and Dependabot alerts. The successful submission shows that Dependency Graph works. Dependabot alerts were verified enabled on 2026-12-12: the alert API answers.

**Still open:** AC-M1.4-03 (bounded Angular remediation, `docs/milestones/M2/ANGULAR_REMEDIATION.md`), AC-M1.1-07, aggregate AC-M1, DR-M2-ELIG and G1-REG. The disposition of DR-REV-A-02 is in DECISION_REGISTER §G.
