# Batch 2A: independent review corrections (REV-B2A-01..06)

The independent review covered exact head `e3ca3046673da4151444804b68218900656635ce` (expected `main` `e7a1e08`). It confirmed the approved targets, Java 21 enforcement, the scope of EXC-SEC-004a-01, the mandatory CI runs 48491040433 and 48491001365, the `mainprotect` ruleset 9185384, the 49 primary findings and byte-identical JSON registers. It then asked for the focused corrections below, on the same branch and draft PR #14.

**REV-B2A-01..06 are independent review tracking items, not primary findings.** `findings.json`, `acceptance_criteria.json` and `milestones.json` are unchanged. No item is accepted or closed by this document.

| Item | Subject | Disposition in this package |
|---|---|---|
| REV-B2A-01 | IPv4 / IPv6 reliability of the runner provider-host blackhole | **Corrected** (§1). Minimal CI isolation correction within the security-control preservation scope. |
| REV-B2A-02 | Docker operational safety: the accidental `before` volume | **Reconciled from records** (§2). Operational deviation disclosed for the owner's decision. Recurrence guards added. |
| REV-B2A-03 | springboot4-dotenv change and isolation tests | Passed focused review. **Preserved, not reopened.** |
| REV-B2A-04 | Migrations CLI `includeOptional` packaging | Passed focused review. **Preserved, not reopened.** |
| REV-B2A-05 | Residual dependency security (Guava reachability; POI, Commons Compress) | **Strengthened** with static analysis ([04 §2a–2b](04-security-assessment.md#2a-native-java-deserialization-reachability-rev-b2a-05)). Not escalated; residual risk is not accepted. |
| REV-B2A-06 | Optional dependency-graph submission failure | **Recommended for M1.4.** Documented only: the job, the action and the workflow permissions are unchanged (§3). |

## 1. REV-B2A-01: provider host blackhole for IPv4 and IPv6

**Defect.** The step "Block provider host names on the runner" appended one IPv4 line, `0.0.0.0 <hosts>`, to `/etc/hosts` and checked `getent hosts`. glibc answers a lookup from `/etc/hosts` only for families that have an entry there, and otherwise falls through to DNS. `getent hosts` asks for IPv6 first. In run 48491001365, attempt 1, the runner's DNS returned AAAA records, and the step logged `generativelanguage.googleapis.com -> 2001:4860:4845:400::` and failed closed. This was a real gap in this defence-in-depth layer: IPv6 lookups on the runner were never blackholed. It was not only a flaky check. The test lanes were not exposed: they run with `--network none` or on an internal network, and the JVM egress guard is unchanged.

**Correction** (commit `efb415b`). New script [`scripts/ci/block-provider-hosts.sh`](../../../../../scripts/ci/block-provider-hosts.sh):
- `entries` writes both sinkholes, `0.0.0.0` and `::`, for the same four provider hosts.
- `verify` checks each family separately and fails closed:
  - IPv4 must resolve to exactly `0.0.0.0`.
  - IPv6 must resolve to exactly `::`.
  - The any-family lookup must return only sinkhole addresses.
  - `getent hosts` (the call that failed) must return exactly `::`.
- Lookups use `getaddrinfo()` with no flags, through Perl's core `Socket` module from perl-base. `getent ahostsv4/ahostsv6` are deliberately not used: they set `AI_ADDRCONFIG`, so their answers depend on the machine's interfaces. The real-glibc self-test exposed this: in a `--network none` container they return nothing even with correct entries.
- No provider request is made. The lookups consult only `/etc/hosts` and the configured resolver.

**Regression evidence (deterministic).**

| Self-test | Cases | Result (local) |
|---|---|---|
| `--self-test`: emulated glibc resolver (`hosts: files dns`) | Upstream DNS IPv4-only, IPv6-only, dual-stack and no answer, against dual-stack entries (4 × pass); the legacy IPv4-only entry with IPv6-only, dual-stack (the run 48491001365 case) and IPv4-only DNS (3 × fail); an IPv6-only entry with IPv4-only and dual-stack DNS (2 × fail); a mixed answer (fail); no entries with dual-stack DNS and with no DNS answer (2 × fail, fail-closed) | **12 / 12** as expected |
| `--glibc-self-test`: real glibc 2.43 (Ubuntu), `eclipse-temurin:21-jdk`, `--network none`, only the script mounted read-only | No entries (fail), legacy IPv4-only (fail), IPv6-only (fail), dual-stack from `entries` (pass) | **4 / 4** as expected |

Each failing case fails for the expected reason. For example, the legacy entry with dual-stack DNS reports `ipv6=[2001:db8::10]` and `getent-hosts=[2001:db8::10]`. The glibc self-test refuses to run outside a disposable container: it needs root, `/.dockerenv` and `RAG_HOSTS_GLIBC_SELFTEST=1`.

**CI wiring** (job "Build and test (JDK 21, root reactor)"):
- A new step "Provider host blackhole self-tests (IPv4-only, IPv6-only, dual-stack; real glibc, no network)" runs both self-tests before the block.
- The block step is now "Block provider host names on the runner (defence in depth, IPv4 and IPv6)".
- Both steps passed on the GitHub runner in runs 48618529772 / 48618542604 (head `efb415b`) and on the final head (PR handoff).

**Preserved:**
- the mandatory check names;
- workflow and job permissions (`contents: read`);
- every third-party action pin;
- the `--network none` unit lane, the internal-network DB lane and its direct-IP / DNS probes (8/8, 2/2);
- the JVM egress guard;
- `mainprotect`.

No legitimate isolation failure is suppressed: every verification failure still fails the job.

## 2. REV-B2A-02: the accidental Docker volume `before`

**Sources.** The only sources are the contemporaneous execution record of the Batch 2A session: the local Claude Code session transcript `f7bdf59a-5785-47c1-8822-65bc399c8a58`, records 163–170, with timestamps in UTC from the client host clock. Nothing was inspected again. The protected legacy volume and container, and every unrelated Docker resource, were not inspected, mounted or touched, and the incident was not recreated.

**Timeline (2026-12-10, UTC).**

| Time | Record |
|---|---|
| 06:13:15.6 | Command issued from the session scratch directory. It wrote a helper `tools/mvnc.sh` with `SRC=$(cygpath -w "$1")` and `docker run --rm --name "rag-b2a-mvn-$RANDOM$RANDOM" --network "$NET" -v "$SRC:/src" -v "<absolute m2 path>:/root/.m2/repository" … maven:3.9.12-eclipse-temurin-21`. It extracted a `git archive` of `HEAD` into the directory `before` and ran `tools/mvnc.sh before bridge -q dependency:tree …`. |
| 06:13:27.6 | Result: exit 2, `Goal requires a project to execute but there is no POM in this directory (/src)`. |
| 06:13:29 | Diagnosis recorded: "The relative path became a Docker named volume called `before`." |
| 06:13:31.9 | Cleanup command: `docker volume inspect before --format '{{.Name}} {{.CreatedAt}}' && docker volume rm before`. The wrapper was then fixed to `SRC=$(cygpath -w "$(cd "$1" && pwd)")` and the build re-run. |
| 06:14:24.5 | Cleanup output: `before 2026-12-10T06:13:25Z`, then `before` (removed). The re-run produced the three dependency trees. |

**Path-handling defect.** `cygpath -w` turns paths containing `/` or `..` into absolute Windows paths, but returns a bare name unchanged. It was re-checked on 2026-12-10: `cygpath -w before` gives `before`, while `cygpath -w ../m2home` gives `C:\…\m2home`. Docker treats a `-v` source that is not a path as a **named volume** and creates it when it is missing. So `-v before:/src` created an empty volume and mounted it at `/src`, which is why Maven found no POM.

**Why the volume was identified as created by this execution, and how strong that evidence is:**
- Its `CreatedAt` (06:13:25Z) lies inside the failing command's own window (06:13:15.6 to 06:13:27.6). A volume that already existed under that name would have been mounted, not created, and its `CreatedAt` would come before the command.
- `/src` was empty, which matches a newly created volume.
- The name is exactly the relative argument.

Limitations:
- No volume listing was taken before the command.
- Labels, driver, mountpoint and usage were not captured.
- Volumes created by `-v` carry no ownership label.
- The client timestamps and Docker's `CreatedAt` come from different clocks (the Windows host and the Docker Desktop VM). They agree to within the 12-second window, but clock skew cannot be ruled out entirely.

The ownership conclusion is therefore **strong circumstantial evidence, not a confirmed label-based attribution**.

**Exact cleanup command:** `docker volume inspect before --format '{{.Name}} {{.CreatedAt}}' && docker volume rm before`. Removal ran only if the exact name existed, and it addressed only that name.

**Could anything else have been affected?** The record shows:
- The container used `--rm` and a unique random name. The maven image declares no `VOLUME` (`.Config.Volumes` is `null`), so no anonymous volume was created.
- The second mount was an absolute bind path, not a volume.
- 33 tool calls in the session have commands that mention Docker or the wrapper. Exactly one of them ran the defective wrapper; every later wrapper call used the corrected one.
- The two local DB-lane runs passed `RAG_IT_M2` as `cygpath -w ../m2home`, which resolves to an absolute path. They resolved Maven offline successfully, which an empty named volume could not have done.
- No command in the session named the protected volume `document-streaming-ingestion-service_postgres_data` or the legacy container `pgvector-db`.
- The only `docker volume rm` in the session is the one above.

There is **no evidence that any other resource was affected**. Absence of impact is not formally proven, for the reasons listed under the limitations above.

**Reconciliation with "no unapproved deviation."** That statement in the implementation report (§7) covered the implementation scope: dependency and code changes under EXC-SEC-004a-01. The incident is an **operational deviation** from the disposable-resource practice: a Docker resource was created that the plan did not intend. The handoff disclosed it (§G), but the implementation report did not record it. The report now does (§7), and the owner decides whether to accept the deviation and the remaining uncertainty.

**Corrective measures:**
1. Session wrapper, outside the repository: it now refuses a source that is not an existing directory, resolves it to an absolute path and uses `--mount type=bind`. That option errors when the source is missing and never creates a named volume. It was re-checked: `mvnc.sh no-such-dir` exits 2 without contacting Docker.
2. Repository (commit `fe5ddce`): [`scripts/ci/run-db-integration-tests.sh`](../../../../../scripts/ci/run-db-integration-tests.sh) took `RAG_IT_M2` unchecked into `-v`, so a bare relative value would have produced the same defect. It now requires an existing directory and passes its absolute host path. This is the same class of guard; CI uses `$HOME/.m2` and is unaffected. Checked: `../m2home` and `C:\…\m2home` resolve to the absolute path, while `m2home` from the wrong directory and a missing name are refused with exit 2.
3. Working rule: bind-mount sources are always absolute, and Docker cleanup addresses only resources whose creation by the current run is recorded (by name or label).

## 3. REV-B2A-06: optional dependency-graph submission (recommendation)

The optional job "Dependency graph submission (main only, optional)" fails inside the pinned `advanced-security/maven-dependency-submission-action` on the aggregator POM's empty dependency graph. The failure is independent of SEC-004a. **Recommendation:** remediate in **M1.4** alongside the SEC-004b / CI scanning work, for example with a newer action release or per-module submission, under an owner decision, because it changes a write-scoped third-party step. Nothing was changed: the job, the action pin and its `contents: write` permission are as before. This recommendation neither accepts nor closes the item.

## 4. Preserved without change

- REV-B2A-03 (springboot4-dotenv and its positive and negative isolation tests) and REV-B2A-04 (`includeOptional`) are unchanged.
- Also unchanged:
  - the Jackson 2 compatibility bridge;
  - the Hibernate 7 deprecation warnings;
  - the three inert Spring AI keys recorded for DEF-021;
  - the HD-16 mocked-provider limitation;
  - AC-M1.1-07 (outstanding);
  - CF-B1-01..09, REV-A-01..06 and REV-B1-01..05;
  - the split obligations and approved deviations;
  - all 49 primary findings.
- No production source, POM, migration, schema, Angular file, API contract or retrieval behaviour changed in this package.

## 5. Changed-file reconciliation

The original handoff said "Changed files (21)". GitHub reported **29** changed files at `e3ca304`, and 29 is correct. The handoff counted the nine documentation files as a single entry:

| Group | Count |
|---|---:|
| POMs | 4 |
| main Java sources | 3 |
| new test classes | 5 |
| rewritten `DotenvIsolationTest` | 2 |
| import-only test changes | 2 |
| test resources (2 removed `.env.properties`, 2 added `config/application.properties`) | 4 |
| documentation | 9 |
| **total** | **29** |

This package adds four files:
- `.github/workflows/maven.yml`
- `scripts/ci/block-provider-hosts.sh` (new)
- `scripts/ci/run-db-integration-tests.sh`
- this evidence file (new)

It also updates three documentation files already in the 29: the implementation report, the M1.3 README and `04-security-assessment.md`. The complete inventory against `e7a1e08` is **33 files**. It is listed in the implementation report §11.
