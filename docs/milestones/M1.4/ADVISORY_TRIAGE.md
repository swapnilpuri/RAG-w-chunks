# Dependency advisory triage (M1.4, SEC-004b): evidence for AC-M1.4-03

**AC-M1.4-03: "no applicable Critical/High advisories (triage record)". Status: OPEN.**

The Maven graph is clean. The npm development toolchain still contains High advisories on `tar`. They are covered by the owner-approved bounded risk exception DR-TAR-01, but under the authorization **a risk exception does not satisfy this criterion**. The decision this needs at G1 is in [README.md §8](README.md#8-decisions-required-at-g1).

All advisory data below was retrieved on 2026-12-11. CI re-queries it on every run, so a newly published advisory fails the build.

## 1. Maven (all scopes, 3 modules)

| Item | Result |
|---|---|
| HD-08b targets | Applied exactly: POI 5.5.1 (`poi-ooxml-schemas` removed), XMLBeans 5.3.0, Commons Compress 1.28.0, Collections4 4.5.0, PDFBox / FontBox / PDFBox-IO 3.0.8, OkHttp 4.12.0 retained, `google-cloud-aiplatform` removed (no `guava-jre` path remains), Guava 33.8.0-android, failureaccess 1.0.3. Resolved list: `mvn dependency:list`, matches DEPENDENCY_TARGET_MATRIX.md. |
| Pinning | An Enforcer execution `rag-dependency-targets` (`bannedDependencies`) allows only these exact coordinates. `banDuplicateClasses` (findAllDuplicates, ignoreWhenIdentical) passes on every module. `scripts/ci/check-enforcer-self-test.sh` shows that seeded fixtures are rejected: the removed dependency, the `guava-jre` path and a duplicate class. |
| OSV, resolved graph | **288 coordinates, 0 advisories** (`scripts/ci/check-maven-advisories.py`). The baseline at 8ddadb7 had 4 affected coordinates (guava ×2, commons-compress, poi-ooxml). The preflight candidate graph had 273 coordinates and 0 advisories. The 15 additional coordinates are Actuator, Micrometer and Prometheus (ARCH-004a) and the MockMvc test starter. |
| Gate | High, Critical, or an advisory without a severity, fails `Build and test (JDK 21, root reactor)`. The gate has an offline decision-logic self-test, and a seeded self-test in which `commons-compress:1.20` must be rejected (4 High). There is no allow-list. |
| Boot jars | Compared with the preflight candidate lists, the only additions are the Actuator, Micrometer and Prometheus jars, and nothing was removed. demorag has 140 jars (127 in the candidate); ingestion has 181 (166). |

**Maven conclusion:** no applicable Critical or High advisory.

## 2. npm (`chat-ui`, regenerated lockfile, 629 packages)

`npm audit` reports 19 vulnerable packages: 0 Critical, 1 High (`tar`) and 18 Moderate. **A production-only audit (`--omit=dev`) reports 0.** Every finding is in the development toolchain, which comes from Angular CLI/build or Karma. None of it is in the shipped bundle.

### 2.1 High: `tar` 7.5.24, covered by DR-TAR-01 (exception, not remediation)

- **Advisories.** The 22 advisories in the approved list:
  - GHSA-25mm-r35j-6hgm, 343g-5v7x-x325, 3wwj-8j6r-q339, 4pf9-5fpx-xmr6, 5qxq-cgm8-6j7r, 6wwr-g865-f46r, 72fp-85cc-g945, 7c32-79xj-j3jp, 9239-v992-p74f, 98v3-7xjr-fg83, 9hmx-4f52-v64x, ffhw-4r4q-5cwv, gvrf-jx37-rjv5, hqgx-p3r3-2cfg, jmj2-9c5q-vw73, mhqm-9wj8-w7r4, mpg7-vg3p-wc3m, p96f-8xj2-g85p (moderate), qv2w-fc3h-pm27, rgjp-p5j7-w36x, wpwg-r92p-fjjh, xm6h-2993-3ch9.
  - The audit reports exactly these 22 IDs, and no other, on `tar`.
- **Paths.** Exactly the two documented ones, verified from the lockfile:
  1. `@angular/cli 20.3.43 → pacote 21.5.1 → tar 7.5.24`
  2. `pacote 21.5.1 → @npmcli/run-script 10.0.4 → node-gyp 12.4.0 → tar 7.5.24`
  - There is a single `tar` copy, marked `dev`.
- **Exposure.** `pacote` runs only for Angular CLI package operations (`ng add`, `ng update`, schematics), and `node-gyp` runs only for native builds.
  - CI installs with `npm ci --ignore-scripts` from the committed lockfile and runs neither command. `npm ci` itself uses npm's bundled `tar`, not the project's.
  - CI has no production credentials and runs an isolated build.
- **Why no fix.** No `tar` version compatible with Angular CLI 20.3.43 exists. The forced 8.x overrides break `pacote` extraction and `node-gyp` header installation (TAR_REMEDIATION_ASSESSMENT.md). An incompatible override is prohibited. Angular CLI 22 has no `tar` dependency.
- **Enforcement.**
  - `scripts/ci/npm-audit-exceptions.json` and `scripts/ci/check-npm-audit.py` waive an advisory only if all of these hold (strengthened by REV-G1-02, without broadening the scope):
    - the exceptions file equals the owner-approved record pinned in the script (the 22 IDs exactly, version, expiry, ancestry, conditions);
    - its ID is listed;
    - it is reported on `tar`, and the advisory's own package is `tar`;
    - the lockfile has exactly one `tar@7.5.24`;
    - its dependents are exactly `pacote@21.5.1` and `node-gyp@12.4.0`;
    - `node-gyp` is required only by `@npmcli/run-script@10.0.4`, which is required only by `pacote@21.5.1`, which is required only by `@angular/cli@20.3.43`, which only the root `devDependencies` names;
    - every package on that ancestry is development-only (`"dev": true`), and none is a root production dependency;
    - the date is no later than **2027-03-11**;
    - `@angular/cli` is below major version 22.
  - Every other High or Critical advisory fails the required check.
  - The gate rejects a missing or malformed report.
  - There is no blanket suppression and no `--audit-level` change.
  - 40 seeded self-test cases prove each condition (11 before REV-G1-02/03); each check is mutation-tested. *(2026-12-12: the 40 cases are kept unchanged; 8 retirement cases bring the total to 48. See below.)*
  - Lifecycle (REV-G1-03): ACTIVE, EXPIRED, ENDED, NOT_APPLICABLE, RETIREMENT_READY or RETIRED. Only ACTIVE waives. A remediated graph passes as RETIREMENT_READY and the entry is then moved to `retired` with evidence. See [G1_CORRECTIONS.md](G1_CORRECTIONS.md) §3.
- **Expiry.** Verified Angular 22 remediation or 2027-03-11, whichever comes first. The gate enforces both mechanically.

### 2.2 Moderate (reported, not enforced; `--audit-level=high` per the plan)

| Advisory | Package (range) | Reached through | Disposition |
|---|---|---|---|
| GHSA-4x64-245j-54h4, GHSA-2xp8-p559-r942, GHSA-9j36-46c5-8qff | `css-what` 2.0.0–8.0.0 | `@angular/build` → `beasties` → `css-select` | Build-time CSS inlining of our own stylesheet only, with no untrusted input. Revisit in the M2 Angular migration. |
| GHSA-qxr8-q827-836c, GHSA-c6wh-w8c3-cv3g | `glob` ≤ 14.0.5 | `karma`, `rimraf` | Test runner only. Revisit in M2. |
| GHSA-g3hv-75wg-m249, GHSA-c859-jr93-m5j4 | `minimatch` 7.0.0–11.0.7 | `glob`, `ignore-walk`, `@tufjs/models` | Toolchain only. Revisit in M2. |
| (inherited, no own advisory) | `@angular/build`, `@angular/cli`, `karma*`, `pacote`, `sigstore`, `tuf-js`, `npm-packlist`, `ignore-walk`, `rimraf`, `beasties`, `css-select`, `@sigstore/tuf`, `@tufjs/models` | — | Each is flagged only because it depends on one of the packages above. |

## 3. Disposition

| Ecosystem | Applicable Critical/High | Status |
|---|---|---|
| Maven | 0 | Clear |
| npm, production | 0 | Clear |
| npm, development toolchain | `tar`: 21 High advisories and 1 Moderate on the approved list, under the DR-TAR-01 exception | **Not clear.** AC-M1.4-03 stays OPEN |

AC-M1.4-03 is **not claimed**. It can pass only after a verified remediation, which is expected with the Angular 22 migration (the target versions need owner approval in M2), or after an owner decision that changes the criterion. See [README.md §8](README.md#8-decisions-required-at-g1).

## Update 2026-12-12: DR-TAR-01 retired (bounded Angular remediation)

On the branch `feature/m2-angular-dependency-remediation`, the Angular 22 migration (CLI 22.3.1) removed `pacote`, `@npmcli/run-script`, `node-gyp` and `tar` from the lockfile. `npm audit` reports 0 High and 0 Critical, and none of the 22 DR-TAR-01 advisories. The gate reported RETIREMENT_READY, and the record was then moved to `retired` and pinned in the script (`RETIRED`).

Of the moderate advisories in §2.2, only `glob` GHSA-c6wh-w8c3-cv3g (Karma toolchain, development-only) remains. The `css-what` advisories are gone.

Full triage: `docs/milestones/M2/ANGULAR_REMEDIATION.md` §5–§6. AC-M1.4-03 stays OPEN until that PR is accepted, merged and post-merge verified.
