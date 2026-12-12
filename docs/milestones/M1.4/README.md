# M1.4: Security, safety and baseline CI corrections (Wave 1 evidence record)

| | |
|---|---|
| Authorization | Owner's consolidated implementation authorization of 2026-12-11 ([docs/execution/authorization](../../execution/authorization/)). Wave 1 = M1.4 and **stops at G1**. |
| Baseline | `main` @ `8ddadb7bc42163166c459b9ffc645628c6647f5c` (PR #15 merge; tree `655e0bf7…`) |
| Branch / PR | `feature/full-project-autonomous-delivery`, draft PR #16 |
| Status | **2026-12-12: M1.4 CONDITIONALLY_ACCEPTED, MERGED AND POST-MERGE VERIFIED; G1 CONDITIONALLY_CLOSED; REV-B2A-06 CLOSED** (PR #16 merged as `4190899`, PR #17 as `7d3b6e0`; run 48936343796 attempt 2; [POST_MERGE_REV-B2A-06.md](POST_MERGE_REV-B2A-06.md) §7). Register statuses are unchanged (G1-REG carried forward). AC-M1.4-03 is addressed by the bounded Angular remediation ([../M2/ANGULAR_REMEDIATION.md](../M2/ANGULAR_REMEDIATION.md)) and stays OPEN until that PR is accepted, merged and post-merge verified. *Historical (before the merge):* G1 review corrections applied (REV-G1-01..05), ready for focused independent reverification ([G1_CORRECTIONS.md](G1_CORRECTIONS.md)). |

## 1. Activation verification (before any change)

| Check | Result |
|---|---|
| Remote `main` | `8ddadb7`, with PR #15 preserved as its second parent (`cfd12a0`), the tree equal to the PR head, and no open PRs |
| CI at baseline | Post-merge run 48835745264: the 3 required checks are green. The optional dependency-graph job failed (REV-B2A-06; root cause reproduced in the plan) |
| Ruleset 9185384 `mainprotect` | Active, strict, 0 bypass actors, 3 required checks, deletion, non_fast_forward, pull_request (0 approvals). **Not changed.** |
| Planning package | 70/70 v0.5 checksums OK; root SHA256SUMS OK; v0.5.1 activation review read and reconciled (22 GHSA IDs match the audit) |
| Wireframes v1.0 | Zip SHA-256 `26c4f41f…de1f` matches (28 screens, 8 sidebar sections) |
| Unrelated owner work | The owner's checkout (`main` @ 1187851, untracked `BLOG.md` and knowledgebase files) was not touched. All work happened in a separate clone. |

## 2. Findings coverage

| Finding | M1.4 change | Evidence |
|---|---|---|
| SEC-001 (HD-11a) | `X-API-Key` filter on `/api/**` and `/actuator/**`:<br>- probes and `/api/rag/v1/health` stay open, as do CORS preflights;<br>- SHA-256 plus constant-time comparison over all keys, with no early exit;<br>- per-key fixed-window rate limit (429 `RATE_LIMITED`, `Retry-After`) and per-key daily question budget (429 `CALL_BUDGET_EXHAUSTED`);<br>- startup refuses no keys, or keys shorter than 24 characters;<br>- disabling is allowed only on a loopback listener (dev profile);<br>- both services bind to `127.0.0.1`. | `ApiKeyFilterTest`, `ApiKeyProtectionTest`, `ApiRateLimitTest`, `SecurityConfigurationTest`, `ApiPathNormalizationEmbeddedServerTest` (REV-G1-01: fail-closed path classification, exact probes only), README smoke |
| SEC-003 | Default logs carry no query, evidence, answer or document text:<br>- `RagExceptionHandler` logs the code and cause *classes* at ERROR, and the stack only at DEBUG;<br>- Gemini error bodies are not logged;<br>- JDBC, vector-store and SQL logs are no longer at DEBUG. | `DefaultProfileLogRedactionTest` (mutation-checked), `IngestionLogRedactionTest`, README smoke |
| SEC-004b (HD-08b) | Exact targets applied and pinned by Enforcer; duplicate classes banned; Maven and npm advisory gates. | [ADVISORY_TRIAGE.md](ADVISORY_TRIAGE.md) |
| SEC-005 | `DocumentSafetyInspector`, content-based and run before any parser:<br>- size limit;<br>- ZIP/OLE2/PDF signatures against the declared type;<br>- `[Content_Types].xml` main part for DOCX vs XLSX;<br>- streamed inflation limits: expanded size, compression ratio, entry count;<br>- POI `ZipSecureFile` limits;<br>- PDF page limit.<br>New non-retryable reason codes, all in `rag.ingestion.safety.*`: `FILE_TOO_LARGE`, `DECOMPRESSION_LIMIT_EXCEEDED`, `CONTENT_TYPE_MISMATCH` and `DOCUMENT_LIMIT_EXCEEDED`. | `IngestionSafetyLimitsTest` |
| SEC-006b | Gemini API key moved from `?key=` to the `x-goog-api-key` header. The tracked `.claude/settings.json` no longer pre-approves `git add`, `git commit` or `git rm`. | `EmbeddingService.buildRequest`, diff |
| SEC-007 (HD-03) | `ApacheSparkCheatSheet.pdf` and `KafkaCheatSheet.pdf` are untracked and ignored; history is not rewritten. New document metadata stores `input/<file name>`, not the host path. | `SourceUriMetadataTest` |
| SEC-010 | CORS origins come from `rag.cors.allowed-origins`, set per profile. An empty value means no CORS; `*` is refused. The accepted mapping (POST `/ask`, credentials) is unchanged. | `CorsConfiguredOriginsTest`, `RagApiContractTest.corsStillAllowsOnlyTheAngularDevServerToPostAsk` |
| FR-MDL-013 | Cloud provider calls are disabled by default in both services:<br>- `PROVIDER_DISABLED` with no provider interaction;<br>- enabling writes a WARN `AUDIT cloud-provider-usage ENABLED` entry;<br>- a provider daily call budget is enforced in `ProviderGateway` (`PROVIDER_BUDGET_EXHAUSTED`). | `CloudProviderGateTest`, `CloudProviderDisabledApiTest`, `CloudEmbeddingGateTest` |
| TEST-001 / DEF-022 (M1.4 slice) | The 2 failing specs are repaired; 5 specs added; unique track key; `aria-live`; production environment file replacement; optional `X-API-Key`; contrast and labels. | 7/7 Angular tests, E2E plus axe |
| TEST-004b | All gates are steps of the required `Build and test (JDK 21, root reactor)` job, each with a negative self-test (§6). | Workflow |
| ARCH-002 | Removed: the unused JPA entities and repositories (including `findSimilarChunks`), `PGVectorType`, `HibernateConfig`, `RagController.javaold`, `poi-ooxml-schemas` (1,872 duplicate classes) and `google-cloud-aiplatform`. Duplicate classes are now banned. | Enforcer, `OoxmlWriteReadRegressionTest` |
| ARCH-004a | Actuator and Prometheus in both services:<br>- liveness;<br>- readiness group (`readinessState`, `db`);<br>- `http.server.requests` histograms;<br>- `rag.ingestion.files` / `rag.ingestion.duration`;<br>- `rag.security.rejections`. | `OperationalEndpointsTest`, `IngestionOperationalEndpointsTest`, README smoke |
| DOC-001 | README rewritten: retrieval, configuration, database, build, run, ingestion, API and troubleshooting. Retired `init.sql`, per-module compose, `vector_ip_ops`, `<#>` and `NEGATIVE_INNER_PRODUCT` references removed. Marked blocks are executed by CI. | `scripts/ci/readme-smoke.sh` |

Carry-forwards:
- **REV-A-02.** The DebugController runtime exclusion is preserved unchanged, as instructed: 404 outside dev plus loopback, verified by the 7 `DebugEndpoints*` suites and `DebugControllerActivationTest`. The class is still packaged.
- **REV-A-04.** The BOM allow-list is unchanged (0 entries).
- **REV-B2A-06.** Pin only (§6).
- **L5 and L7.** Resolved by the frontend lane and HD-08b.

## 3. Engineering decisions within the authorization (for review)

1. **Interim API protection is a servlet filter, not Spring Security.** The milestone sketch says "Spring Security (minimal)". Spring Security is not among the approved dependency targets, and HD-11a needs no more than this. OIDC/Keycloak is M3.2. Reviewer: accept or request Spring Security.
2. **HD-11a's "local" profile is the existing `dev` profile.**
3. **The FR-MDL-013 gate sits at `ProviderGateway`** (query path) and at the ingestion `TextEmbedder` bean. The hermetic test configuration opens it only for Mockito doubles. The real clients are excluded and egress is blocked.
4. **Content-type detection uses byte signatures plus OOXML `[Content_Types].xml`**, not Apache Tika. The SEC-005 text mentions Tika, which is not an approved dependency. An unknown binary falls through to the parser and stays `EXTRACTION_FAILED`, as accepted.
5. **The `java.util.zip` OOXML fixtures (`OoxmlFixtures`) are kept, and POI-written fixtures are added** (golden plus write→read), instead of replacing them. Existing accepted tests stay byte-for-byte unchanged.
6. **`ChunkingService`, `DocumentProcessor` and `IngestionService` are retained.** Accepted tests reference them, and they are the M6 baseline strategy (ARCH-002 recommendation).
7. **The ingestion service's Actuator endpoints are not behind an API key.** The service has no API of its own; it listens on `127.0.0.1:8082` and exposes only health and Prometheus. demorag's `/actuator/prometheus` requires a key.
8. **The Angular API key in `environment.ts` is optional and empty.** A browser-shipped key is a client identifier, not a secret; the README says so.
9. **`dependency:analyze` is reported, not enforced.** Making it a gate needs a reviewed baseline of declared and used dependencies.
10. **Wireframe register reconciled at this first docs checkpoint.** `docs/design/wireframes.json` `nav_group` now follows the accepted v1.0 prototype's 8 sidebar sections. The six MERGE_CANDIDATE/OPTIONAL screens are reassessed to match their group neighbours, because v1.0 implements them as separate routes: WF-006 and WF-022 are REQUIRED; WF-007, WF-008, WF-011 and WF-019 are REQUIRED_LATER. Each changed row keeps its previous value in Notes. `PROPOSED_WIREFRAME_REGISTER.md` was regenerated with a generator that first reproduced the committed file byte-for-byte (the M0 method). Counts are now 17 REQUIRED and 11 REQUIRED_LATER.
11. **The workspace-artifact check skips `chat-ui/node_modules`.** The frontend lane installs third-party packages, and one of them is a directory named `input` (`@inquirer/input`). Only that git-ignored dependency tree is excluded. The `.env`/`input`/`archive`/`failure` search still covers every other path, and the `git status --porcelain` cleanliness check is unchanged. Verified locally: a test-created `demorag/input` and a `chat-ui/.env` are still reported.

## 4. Deviations and open items (not claimed)

| Item | Status |
|---|---|
| AC-M1.4-03 | **OPEN.** The npm toolchain `tar` is under DR-TAR-01; the exception does not satisfy the criterion ([ADVISORY_TRIAGE.md](ADVISORY_TRIAGE.md)) |
| AC-M1.1-07 | **OPEN, not authorized.** The protected legacy database was not accessed |
| AC-M1 | **OPEN** (aggregate) |
| AC-FR-QRY-016 | Partial. The budget is never exceeded, and matches are never displaced (2,000 random cases plus IT). "100% of benchmark queries" needs the evaluation set and a real tokenizer (L2) |
| AC-FR-CHAT-014 | Partial. 0 LLM calls on NO_EVIDENCE is evidenced. Abstention accuracy on an unanswerable set needs real retrieval and model evaluation; not measured, and no paid calls are authorized |
| AC-FR-QRY-014 | Partial. Exact duplicates are traced by a new test. Near-duplicate filtering is not implemented |
| AC-FR-RET-001/002 | Traced with a deviation: there is no pluggable strategy registry, and the ids are `basic-v1` / `enhanced-v1` |
| AC-FR-MDL-002 | Traced with a deviation: there are no recorded-response replay tests for the Gemini adapter |
| AC-FR-KB-004 | Traced as a composite (route half plus pipeline-to-READY half); there is no single drop-to-READY database test |
| Testcontainers (milestone "testing" line) | The disposable DB lane replaces it (ADR-0001; existing AC-M1.1-02 deviation) |
| XLSX formula cells | Extracted as formula text (`B2*2`), not the cached value. This is existing behaviour, recorded for M6 and not changed |
| README smoke | Linux CI only. It is not executable on the Windows host used for development (no JDK 21 there); CI is the evidence |

All 53 M1 records with their M1.4 disposition: [AC_RECONCILIATION_M1.csv](AC_RECONCILIATION_M1.csv). This includes the 14 trace-by-ID records, now traced by test name: 9 traced, 3 traced with deviation, 1 composite and 1 partial. Superseded assertions: [SUPERSEDED_TEST_ASSERTIONS.md](SUPERSEDED_TEST_ASSERTIONS.md).

## 5. Test evidence (local, isolated: JDK 21 container `maven:3.9.12-eclipse-temurin-21`, `--network none`, no `.env`)

| Lane | Baseline (8ddadb7) | M1.4 | Notes |
|---|---|---|---|
| Unit (migrations / demorag / ingestion) | 26 / 136 / 117 = 279 | **26 / 161 / 138 = 325**, 0 failures, 0 skipped | Egress guard: every denied lookup is a deliberate probe |
| DB integration (disposable PG17 + pgvector 1.0.0) | 43 / 22 / 28 = 93 | **43 / 22 / 28 = 93**, 0 skipped | Required suites present, including `IngestionOwnershipIT`. Probes: reachable 1, direct-IP blocked 8/8, DNS blocked 2/2 |
| Compose smoke | 16 | **16/16** | Disposable project; protected-name refusals pass |
| Angular (headless Chrome) | 2, both failing | **7/7** | |
| Chat E2E plus axe | none | **12/12 checks**; axe 0 violations (any impact) | Seeded critical violations rejected |
| Enforcer self-test | none | 3/3 fixtures rejected by the named rule | |
| npm gate self-test | none | 11/11 | |
| Maven gate | none | self-test 6/6; seeded `commons-compress:1.20` rejected (4 High); live 288 coordinates, 0 | |
| Secret scan | none | planted token detected; tree clean | |

New test classes:
- demorag: `ApiKeyFilterTest`, `ApiKeyProtectionTest`, `ApiRateLimitTest`, `SecurityConfigurationTest`, `CorsConfiguredOriginsTest`, `CloudProviderGateTest`, `CloudProviderDisabledApiTest`, `OperationalEndpointsTest`, `DefaultProfileLogRedactionTest`, and `ContextBuilderTest.eachDocumentChunkAppearsAtMostOnceInTheContext`.
- ingestion: `IngestionSafetyLimitsTest`, `GoldenExtractionTest`, `OoxmlWriteReadRegressionTest`, `CloudEmbeddingGateTest`, `IngestionLogRedactionTest`, `SourceUriMetadataTest`, `IngestionOperationalEndpointsTest`.

## 6. CI enforcement

The ruleset and job names are unchanged. Each new gate is a **step of the required job** `Build and test (JDK 21, root reactor)`. None is a separate job that could be skipped, and none has `continue-on-error`.

| Gate | Negative verification |
|---|---|
| Secret scan (gitleaks v8.30.1 by digest, no network) | A planted GitHub-format token must be detected |
| Dependency targets and duplicate classes (Enforcer) | 3 seeded fixtures must be rejected by the named rule |
| Maven advisories (OSV) | Offline decision-logic cases; a live seeded vulnerable coordinate must fail |
| npm advisories (DR-TAR-01 bounded) | 40 seeded cases after REV-G1-02/03 (pinned approved record, complete ancestry, development-only, expiry, Angular 22, retirement lifecycle); originally 11 |
| Angular build and tests | Repaired specs; the track-key test was mutation-checked |
| Chat E2E plus axe | A seeded page with critical violations must fail |
| README smoke | Assertions on 401, PROVIDER_DISABLED, metrics authentication, log redaction and readiness DOWN |

The exact-head CI run IDs are recorded in the PR handoff.

REV-B2A-06:
- The optional dependency-graph job's action pin changed from `571e99a…` (v2.0.0) to `a64327a7329c9939cf675e458452febe1894a70c` (v6.0.1, the tag verified to resolve to this SHA). Permissions, condition and `continue-on-error` are unchanged.
- The job runs only on `main`, so verification happens after the merge, at G1.
- *Post-merge (2026-12-11):* run 48924124188 failed before Maven started (`Unable to locate executable file: mvnw`; `directory: .` gives the action a bare `mvnw` that is looked up on PATH only). REV-B2A-06 stays OPEN. Correction and evidence: [POST_MERGE_REV-B2A-06.md](POST_MERGE_REV-B2A-06.md).
- Dependabot alerts were not changed. They were recorded as disabled on 2026-12-11; enabling them is an owner action.

## 7. Protected resources and provider use

- Not accessed, mounted, inspected or modified: the legacy database, the container `pgvector-db` and the volume `document-streaming-ingestion-service_postgres_data`.
- Every Docker resource used was disposable, uniquely named and labelled, and removed by its own script.
- No paid or external AI-provider call was made, and no local model inference was used.
- OSV.dev and the npm registry received only public package coordinates.

## 8. Decisions required at G1

> **Owner decisions recorded 2026-12-11 (post-merge):** item 2 accepted; item 3 allocations approved; item 4 preserved as an owner obligation; item 5 confirmed; item 6 approved (with the eight navigation sections); item 7 option (a), with durable and distributed budgets allocated to M3.1; item 8: DR-NG-RESEQ approved subject to DR-NG-MIG targets, while DR-M2-ELIG stays pending. M1.4 is conditionally accepted at `a6fcc37`. AC-M1.4-03, AC-M1.1-07 and AC-M1 remain OPEN. G1 is not declared closed. See [POST_MERGE_REV-B2A-06.md](POST_MERGE_REV-B2A-06.md) §5.

1. **AC-M1.4-03 and DR-TAR-01.** The npm toolchain `tar` cannot be remediated on Angular 20. Choose one:
   - **(a)** accept G1 with AC-M1.4-03 **OPEN**, like AC-M1.1-07, under DR-TAR-01. *(Corrected per REV-G1-05: this option previously added "and let M2 proceed". DR-TAR-01 does not permit M2. M2 dependency eligibility with AC-M1.4-03, AC-M1.1-07 and AC-M1 OPEN is a separate owner decision, DR-M2-ELIG, and no M2 dependency exception is authorized.)*
   - **(b)** hold G1 until Angular 22 is approved and verified.
   - The proposed bounded Angular-remediation resequencing (DR-NG-RESEQ) is recorded as **pending owner approval** ([G1_CORRECTIONS.md](G1_CORRECTIONS.md) §5).

   *Recommendation for the G1 question only: (a).* The production audit is clean. The exposure is limited to the CLI package-operations path, which CI does not exercise. Expiry is enforced mechanically. This recommendation does not cover M2 eligibility.
2. **Deviation 3.1 (filter instead of Spring Security).** Accept as the interim boundary until M3.2.
3. **AC-FR-RET-001/002, MDL-002, KB-004, QRY-014, QRY-016, CHAT-014.** Accept the traced, composite or partial dispositions as recorded, or assign the remaining work to a milestone.
4. **Dependabot alerts.** Enable them (owner action; repository settings were not changed).
5. **Third-party files.** Confirm the provenance of `AppF_CreditRiskAssessment.docx` and `Applications.xlsx`, which are still tracked (DR-KB-PROV; the evidence found is in [G1_CORRECTIONS.md](G1_CORRECTIONS.md) §6.8).
6. **Wireframe dispositions.** Confirm the six reassessed screens (decision 3.10), or set other values.
7. **Budgets (DR-BUDGET-01).** Process-local daily budgets: restart and multi-instance limitations ([G1_CORRECTIONS.md](G1_CORRECTIONS.md) §4).
8. **M2 dependency eligibility (DR-M2-ELIG) and Angular resequencing (DR-NG-RESEQ).** Both pending.

**Recommended disposition:** independent review, then G1 acceptance with limitations. The limitations are AC-M1.4-03 OPEN under DR-TAR-01, AC-M1.1-07 OPEN, AC-M1 not claimed, and the partial items in §4. The PR is not merged.

## 9. Obligations preserved

- Carried forward unchanged and not weakened:
  - CF-B1-01..09;
  - REV-A-01..06;
  - REV-B1-01..05;
  - REV-B2A-01..06 (-06 corrected by pin only);
  - REV-B2B-01..09 and REV-B2B-03-R1: ingestion ownership cannot be disabled, and `IngestionOwnershipIT` remains a required suite.
- Dataset schema validation and its negative self-test remain in the required Hygiene check.
- The DebugController exclusion is preserved.
- No test was deleted, skipped or weakened.
