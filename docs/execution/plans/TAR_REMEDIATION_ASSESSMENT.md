# npm `tar` advisory: compatibility assessment and risk-exception proposal

Assessed on 2026-12-11 in disposable scratch copies of `chat-ui` at 8ddadb7, outside the repository. The repository lockfile was not modified, and no override was applied to the repository. **No risk exception is approved.**

## 1. Advisories

`npm audit` on the approved Angular 20 candidate reports **22 advisories against `tar` 7.5.24**: 21 High and 1 Moderate. The minimum patched version is **8.0.2**, and the current latest is 8.1.7 (engines: Node ≥ 22).

| Advisory | Severity | Affected |
|---|---|---|
| GHSA-25mm-r35j-6hgm | High | >=7.5.22 <8.0.0 |
| GHSA-mhqm-9wj8-w7r4 | High | <8.0.0 |
| GHSA-jmj2-9c5q-vw73 | High | >=7.5.5 <8.0.0 |
| GHSA-hqgx-p3r3-2cfg | High | <8.0.0 |
| GHSA-gvrf-jx37-rjv5 | High | <8.0.0 |
| GHSA-6wwr-g865-f46r | High | >=7.5.22 <8.0.0 |
| GHSA-4pf9-5fpx-xmr6 | High | >=7.5.5 <8.0.0 |
| GHSA-3wwj-8j6r-q339 | High | >=7.5.5 <8.0.0 |
| GHSA-98v3-7xjr-fg83 | High | >=7.5.22 <8.0.0 |
| GHSA-wpwg-r92p-fjjh | High | <8.0.0 |
| GHSA-rgjp-p5j7-w36x | High | >=7.5.0 <8.0.0 |
| GHSA-qv2w-fc3h-pm27 | High | <8.0.0 |
| GHSA-p96f-8xj2-g85p | Moderate | >=7.0.0 <8.0.0 |
| GHSA-mpg7-vg3p-wc3m | High | <8.0.0 |
| GHSA-ffhw-4r4q-5cwv | High | <8.0.0 |
| GHSA-7c32-79xj-j3jp | High | <8.0.2 |
| GHSA-72fp-85cc-g945 | High | >=7.5.22 <8.0.0 |
| GHSA-xm6h-2993-3ch9 | High | <8.0.0 |
| GHSA-9hmx-4f52-v64x | High | <8.0.0 |
| GHSA-9239-v992-p74f | High | <8.0.0 |
| GHSA-5qxq-cgm8-6j7r | High | <8.0.0 |
| GHSA-343g-5v7x-x325 | High | <8.0.0 |

Most concern extraction: symlink or path containment escapes, PAX or ustar parsing differentials, and extraction deadlocks.

## 2. Dependency paths (devDependencies only)

```
@angular/cli@20.3.43 -> pacote@21.5.1 (exact pin) -> tar@^7.4.3
@angular/cli@20.3.43 -> pacote@21.5.1 -> @npmcli/run-script@10.0.4 -> node-gyp@12.4.0 -> tar@^7.5.4 (deduped)
```

No in-range fix exists:
- Every pacote release, including the latest 22.0.2, declares `tar ^7.4.3`.
- `@angular/cli` 20.3.43 and 21.2.33 both pin pacote 21.5.1 exactly.
- Only node-gyp ≥ 13 moves to `tar ^8.0.2`.

## 3. Candidate evaluation (scratch, Node 24.13.1, npm 11.8.0)

| Check | tar 7.5.24 (no override) | override tar 8.0.2 | override tar 8.1.7 |
|---|---|---|---|
| `npm install` / lock resolution | ✅ | ✅ | ✅ |
| `npm ci` from the generated lock | ✅ | – | ✅ |
| `ng build --configuration production` | ✅ | – | ✅ |
| `ng test` headless (ChromeHeadless) | ❌ 2/2 (pre-existing, same on the unmodified lock) | – | ❌ 2/2 (same pre-existing failure) |
| `ng version`, `ng update` (analysis) | ✅ | – | ✅ |
| **`pacote.extract()`** (the tar consumer inside the CLI's pacote) | ✅ | ❌ `TypeError: this.dest.on is not a function` | ❌ same |
| **`node-gyp install`** (header download and extract) | ✅ | – | ❌ `TypeError: extract needs input or file` |
| `npm audit` | 19 (1 high: tar) | 18 (0 high) | 18 (0 high) |

**Result: no compatible secure `tar` target exists for Angular CLI 20.3.43.** `tar` 8 changed its stream-mode `extract()` API. An override clears the audit, but it **breaks both of tar's consumers**. That would hide the advisory while leaving the code paths broken, so it is not an acceptable remediation.

**Reachability:** The Angular CLI 20.3.43 source calls only `pacote.packument()` and `pacote.manifest()` (`src/utilities/package-metadata.js`), which are metadata fetches. It never calls `pacote.extract()` or `tarball()`, and it never invokes node-gyp. In this project, `tar` extraction code runs only if a developer uses npm-level tooling that goes through this pacote copy. It is not present in the build output, and `ng build`, `ng test` and `ng serve` do not reach it. This is reduced exposure, not proof that the advisories are inapplicable. The owner has said development-only status alone is not enough, so the decision below remains open.

## 4. Forward resolution

Angular CLI **22.3.1** no longer depends on pacote. A lockfile-only scratch probe of `@angular/cli` 22.3.1 plus `@angular/build` 22.3.1 resolves **no `tar` at all**, and `npm audit` reports 0. The planned M2 migration (20 → 21 → 22) therefore removes the advisory structurally. Angular 21 alone does not, because 21.2.33 still pins pacote 21.5.1.

## 5. Narrowly scoped risk-exception proposal (DR-TAR-01, NOT APPROVED)

| Field | Proposal |
|---|---|
| Scope | Exactly the 22 GHSA IDs in §1, for `tar` 7.5.x, **only** on the two paths in §2 under `@angular/cli` 20.3.43. Any other path, any other package, or any new tar advisory is outside the exception and fails the gate. |
| Justification | No compatible patched version exists (evidence §3). An override breaks both consumers. The CLI does not invoke extraction. Development dependency only, absent from build artifacts. |
| Compensating controls (M1.4) | (1) CI installs only with `npm ci` from the committed lock (integrity-checked) and never runs `ng add`, `ng update` or `npm install <pkg>`. (2) The npm audit gate fails on any High or Critical *except* an allow-list keyed to these exact GHSA IDs **and** the exact dependency path. The gate fails if the path or the version changes. (3) A CI assertion that `tar` resolves only under `@angular/cli`. (4) Developer guidance: do not run `ng add` or `ng update` against untrusted registries or tarballs before the migration. |
| Expiry | The earlier of: completion of the M2 Angular 22 migration, **or 2027-03-11**, **or** a pacote release supporting `tar` 8. After expiry the gate fails automatically: the allow-list carries the date. |
| Effect on AC-M1.4-03 | AC-M1.4-03 ("no applicable Critical/High advisories, triage record") could pass at G1 **only** with this exception approved. Without it, AC-M1.4-03 stays OPEN at G1 until the M2 migration. |
| Alternatives | (a) Approve this exception. (b) Keep AC-M1.4-03 OPEN through G1 and close it after the M2 migration. M1 is already not fully closable because of AC-M1.1-07. (c) Authorize bringing the Angular 22 migration forward into M1.4. This is not recommended: Angular 22 needs TypeScript 6.0 and Node ≥ 22.22.3 / 24.15, and M2 is the planned place. |
| Recommendation | **(a)**, with the controls and expiry above. (b) is the conservative fallback. |

Evidence: `evidence-activation-2026-12-11/npm-tar/` (audits, logs, scratch lockfiles, pacote and node-gyp logs, Angular 22 probe).
