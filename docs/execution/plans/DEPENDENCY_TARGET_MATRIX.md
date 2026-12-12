# HD-08b exact dependency target matrix (v0.5)

Status: **owner-approved on 2026-12-11, subject to engineering verification in M1.4.** This is not implementation authorization. Do not substitute other versions without a new owner approval.

Baseline: `main` 8ddadb7 (tree 655e0bf). All earlier approved framework versions and deviations stay as they are: Spring Boot 4.1.3, Spring AI 2.0.3, Camel 4.22.3 (EXC-SEC-004a-01), Java 21 with Enforcer `[21,22)`, Flyway 11.7.2, springboot4-dotenv 5.1.0, and the Jackson 2 bridge for the Gemini REST client.

## A. Maven (root POM properties and dependencyManagement; ingestion POM)

| # | Coordinate | Baseline | Approved target | Kind | Evidence |
|---|---|---|---|---|---|
| 1 | org.apache.poi:poi, poi-ooxml, poi-scratchpad | 5.2.5 | **5.5.1** | `poi.version` | Preflight candidate probe: 117/117 ingestion tests plus DOCX/XLSX write→read. OSV clean (re-queried during activation). |
| 2 | org.apache.poi:poi-ooxml-schemas | 4.1.2 | **REMOVE** (dependency, management entry, property) | removal | 1,872 duplicate classes with poi-ooxml-lite (ARCH-002) |
| 3 | org.apache.xmlbeans:xmlbeans | 5.1.1 | **5.3.0** | `xmlbeans.version` | The version POI 5.5.1 declares |
| 4 | org.apache.commons:commons-compress | 1.24.0 | **1.28.0** | `commons-compress.version` | Clears CVE-2024-25710 and CVE-2024-26308, and the ARCH-002 `NoSuchMethodError` on DOCX/XLSX write (reproduced at baseline, cleared on candidate) |
| 5 | org.apache.commons:commons-collections4 | 4.4 | **4.5.0** | `commons-collections4.version` | POI alignment |
| 6 | org.apache.pdfbox:pdfbox, fontbox, pdfbox-io | 3.0.0 | **3.0.8** | `pdfbox.version` (pdfbox-io and fontbox follow transitively) | Maintenance, no advisory |
| 7 | com.squareup.okhttp3:okhttp | 4.12.0 | **4.12.0 (retain)** | none | okio 3.6.0 clean |
| 8 | com.google.cloud:google-cloud-aiplatform | 3.34.0 | **REMOVE** (dependency, management entry, property) | removal | Unused: no import, configuration or reflection reference. Boot jar shrinks from 222 to 167 jars. |
| 9 | com.google.guava:guava (jre variant, ingestion) | 32.1.3-jre | **eliminated** by row 8 | removal | It was the only path (GHSA-xxph-c9ww-hj94) |
| 10 | com.google.guava:guava (android variant, demorag) | 33.4.0-android | **33.8.0-android** | managed in root dependencyManagement | Variant kept |
| 11 | com.google.guava:failureaccess | 1.0.2 | **1.0.3** | managed | – |

These follow transitively from the approved POI and Compress versions. They need no pin of their own and so involve no substitution. M1.4 must confirm them in the committed dependency tree:

| Coordinate | Resolved |
|---|---|
| poi-ooxml-lite | 5.5.1 |
| commons-io | 2.21.0 |
| commons-lang3 | 3.20.0 (new, brought in by commons-compress 1.28) |

A different resolved version of any of these is an escalation trigger.

**Verification status of the inputs:** `main` has not changed since the preflight, so the preflight Maven evidence still applies, and it was not re-run. The scratch POM diff (`preflight-2026-12-11/scripts/candidate-scratch-pom.diff`) matches rows 1–11 exactly. The resolved candidate graph has 273 coordinates, with no guava-jre and no aiplatform. OSV was queried again during activation (2026-12-11) for all 16 target coordinates and returned 0 advisories: `evidence-activation-2026-12-11/maven/osv-approved-targets.json`.

**Not yet verified, so required in M1.4:**
- DB lane and compose smoke on the changed boot jars.
- Enforcer `banDuplicateClasses` and an upper-bound check for the POI family and Guava.
- A permanent OOXML write→read regression test.
- An advisory gate in CI.

## B. Angular (`chat-ui`)

| Package | Lock baseline | Approved target |
|---|---|---|
| @angular/common, compiler, core, forms, platform-browser, router | 20.3.6 | **20.3.36** |
| @angular/compiler-cli | 20.3.6 | **20.3.36** |
| @angular/cli, @angular/build | 20.3.6 | **20.3.43** |
| typescript / zone.js / rxjs | 5.9.3 / 0.15.1 / 7.8.2 | **retain** |

Evidence from the activation scratch run, using the candidate `package.json` with a freshly resolved lock:
- `npm install` and `npm ci` from the generated lock both pass.
- The production `ng build` passes.
- `ng version` and `ng update` (analysis only) pass.
- `npm audit`: 19 findings (0 critical, **1 high: `tar`**, 18 moderate). The lockfile at baseline has 60.
- `ng test` (ChromeHeadless) fails 2/2, the same as on the **unmodified 8ddadb7 lockfile**. This is a pre-existing spec defect, not a dependency effect (see M1.4_VERIFICATION_PLAN.md §3).

The transitive packages (vite, esbuild, rollup, piscina, tar 7.5.24) come from the regenerated lock in M1.4. The scratch lockfiles in the evidence folder must not be committed.

**Node:** CI must pin Node 22 LTS (≥ 22.12) or 24 LTS. Angular 20 engines: `^20.19 || ^22.12 || >=24`.

## C. Explicitly not approved

- POI 6.x, OkHttp 5.x, Guava -jre 33.8.0 (fallback only if aiplatform were kept).
- Any Angular 21 or 22 version (M2 migration; exact targets need separate approval).
- Any `tar` override (see TAR_REMEDIATION_ASSESSMENT.md).
- Any change to Boot, Spring AI, Camel or the Java range.

## D. Angular migration targets (DR-NG-MIG, approved and implemented 2026-12-12)

This supersedes section B for `chat-ui` on the remediation branch. Section B stays as the HD-08b record of the Angular 20 baseline.

| Package | Angular 21 transitional checkpoint (D1; non-releasable) | Final |
|---|---|---|
| @angular/common, compiler, core, forms, platform-browser, router | 21.2.27 | **22.3.3** |
| @angular/compiler-cli | 21.2.27 | **22.3.3** |
| @angular/cli, @angular/build | 21.2.33 | **22.3.1** |
| typescript / zone.js / rxjs | 5.9.3 / 0.15.1 / 7.8.2 | **6.0.3 / 0.16.3 / 7.8.2** |
| istanbul-lib-instrument (dev, D2) | – | **6.0.3** |
| Node (CI) / `engines.node` | 24.24.0 / unchanged | **24.24.0 / `^22.22.3 \|\| ^24.15.0`** |

Final graph: no `tar`, `pacote` or `node-gyp`; `npm audit` reports 0 High and 0 Critical; DR-TAR-01 is retired. Evidence: `docs/milestones/M2/ANGULAR_REMEDIATION.md`.
