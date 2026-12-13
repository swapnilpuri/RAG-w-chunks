# G2 consolidated decision package

- **Status:** Proposed for owner decision at G2. **Nothing in this document is approved.**
- **Authority:** DECISION_REGISTER §H (general M2 authorized to proceed toward G2; mandatory approvals preserved).
- **Rule:** each decision blocks only the work that depends on it. All other M2–M3.2 work continues and is delivered in the consolidated G2 draft PR.
- **Dependencies:** this PR adds **no** new Maven artifact, Maven plugin, npm package or container image. Every target below is a **candidate**, checked as published on 2026-12-12 from public registry metadata (read-only). Before any implementation it is re-verified for advisories and compatibility, and the result is recorded with the implementation.

## 1. Architecture and review approvals

| ID | Decision | Evidence | Recommendation |
|---|---|---|---|
| **AC-M2-01** | Approve the detailed ADRs 0003–0011 | `docs/architecture/decisions/ADR-0003`…`ADR-0011`. Amendment made during this PR, for review: ADR-0005 §6 references the embedding profile from each chunk through the registry's 64-bit `content_key` (`BIGINT`) rather than the text id. This keeps per-embedding provenance (FR-EMB-004). It is required to keep the HNSW stage-1 plans asserted by `RetrievalBenchmarkIT` (see §4, finding G2-F-01). | Approve |
| **AC-M2-03** | Accept the threat-model review | `docs/engineering/THREAT_MODEL.md`, `SECURITY_ARCHITECTURE.md`. Implemented controls are tested: authorization probing (`AuthorizationProbingIT`), trace access (`TraceAccessIT`), registry and grants (`RegistryGrantsIT`). Controls marked "B — DR-G2-HD11B" stay open. | Accept, with the HD-11b residual risk R-1 recorded |
| **DR-BL-0** | Baseline-0 numbers, thresholds, golden and holdout sets | ADR-0008. Produced only by the retrieval-only runner with the synthetic embedder (zero paid calls). FR-CHAT-012 stays OPEN until a faithfulness threshold exists. BASELINE-0 **is in this PR**: `docs/milestones/M3.1/BASELINE-0.md` (PROPOSED). Owner inputs: (a) accept the synthetic numbers as Baseline-0 or not; (b) a similarity threshold for the synthetic profile: the production 0.3, set for the provider's scores, makes 7 of 9 answerable questions abstain on hash vectors, and it was kept unchanged rather than tuned without approval; (c) regression tolerance for AC-M3.1-06. | Decide at G2 |

## 2. Exact dependency targets (candidates)

### DR-G2-HD11B — identity provider (ADR-0007; NFR-AUTHN-001, AC-M3.2-02)

| Component | Candidate exact target | Notes |
|---|---|---|
| `spring-boot-starter-oauth2-resource-server` | Managed by Spring Boot 4.1.3 (Spring Security **7.1.3**) | No version override. Adds JWT validation of issuer, audience, expiry and signature. |
| Keycloak (local Compose profile only) | `quay.io/keycloak/keycloak:26.8.2@sha256:b12c63c23040beff917078db3d32acfefae21383dc96362cd4b47dd7a9e3ec43` | Disposable dev realm. Never a production identity provider in this repository. |
| Angular OIDC client | `angular-oauth2-oidc` **22.0.2** (peer `@angular/core >=22.0.0`) | Authorization Code + PKCE (WF-001). Tokens are kept in memory, never in `localStorage`. |

**Blocked until approved:** the OIDC authenticator, the WF-001 OIDC flow and AC-M3.2-02 (OIDC login E2E). **Not blocked:** API-key subjects, knowledge-base scope, grants, document ACLs, audit and the probing suite (AC-M3.2-01, AC-M3.2-03).

### DR-G2-HD14 — tracing export and dashboards (ADR-0006; AC-M3.1-02, AC-M3.1-03)

| Component | Candidate exact target | Notes |
|---|---|---|
| `micrometer-tracing-bridge-otel` | Managed by Spring Boot 4.1.3 (**1.7.3**) | Replaces nothing. The in-app W3C `traceparent` and trace store stay. |
| `opentelemetry-exporter-otlp` | Managed by Spring Boot 4.1.3 (**1.62.0**) | Off by default. Exports only when an endpoint is configured. |
| Jaeger (Compose profile `observability`) | `jaegertracing/jaeger:2.23.0@sha256:3823829974ccfc2485d2e48b165579091f32295022ae80ca49704e2f4834116e` | Local only |
| Prometheus | `prom/prometheus:v3.17.0@sha256:a6f2ddb4d32d78318cb4b13444db5bc15121785be19b74599ae1067a9a20761c` | Local only |
| Grafana | `grafana/grafana:13.2.8@sha256:21cd774902828eb975f41b9364031b109bddd60f497f7372162eb7727aaccbc4` | Local only. Dashboards provisioned from the repository. |

**Blocked until approved:** the cross-process span export (UI→API→DB→provider in an external backend) and the dashboards. **Not blocked:** trace ids, the `traceparent`/`X-Trace-Id` headers, the stored execution traces and the trace explorer API.

### DR-G2-QA — static analysis, coverage, diagrams (QUALITY_GATES; NFR-MNT-001, NFR-TST-002)

| Component | Candidate exact target | Notes |
|---|---|---|
| `spotbugs-maven-plugin` | **4.10.5.0** (SpotBugs 4.10.5) | Build-time only |
| `jacoco-maven-plugin` | **0.8.16** | Coverage target ≥ 70% (proposed value) for `rag-core` and the named service packages |
| ESLint | `eslint` **10.17.0**, `angular-eslint` **22.8.0**, `typescript-eslint` **8.75.0** | Dev-only. `typescript-eslint` 8.75.0 declares `typescript >=4.8.4 <6.1.0`, which covers the pinned TypeScript 6.0.3. |
| PlantUML | `net.sourceforge.plantuml:plantuml` **1.2026.10** | Optional. Diagrams stay Mermaid unless approved. |

Until approved, NFR-MNT-001 and NFR-TST-002 are **PARTIAL**.

## 3. Other open items carried to G2

| ID | State |
|---|---|
| FR-CHAT-012 | OPEN until DR-BL-0 sets a faithfulness threshold |
| AC-M1.1-07 | OPEN_NOT_AUTHORIZED (no protected legacy database access) |
| AC-M1 (aggregate), G1-REG | OPEN, carried forward |
| Section C external verifications | Unchanged: live answers, real-corpus recall, judge calibration, pen test, restore drill and the others. Never satisfied by mocks. |

## 4. Findings resolved during the PR (for the reviewer)

| ID | Finding | Resolution |
|---|---|---|
| **G2-F-01** | After V4/V5, `RetrievalBenchmarkIT` failed: only 2 of the 4 settings used the HNSW index (≥ 3 required); `(candidates 10, ef_search 10)` fell back to a sequential scan. The baseline on `main` uses the index there. Root cause (pgvector `hnswcostestimate`): the startup-cost discount applies only when the estimated index pages (≈ 225 at ef_search 10 on 10k tuples) exceed the heap pages. The per-chunk text profile id (≈ 47 bytes) plus `kb_id` grew the heap from 163 to 243 pages. The scope wrapper was not the cause: the original SQL flips the same way on the V5 schema. | V4 stores the profile reference as the registry's `content_key BIGINT` (the same 64-bit hash prefix, checked against the body; deterministic, no sequence). The heap is ≈ 192 pages and the original and scoped statements use the index at `(10,10)`. **The assertion is unchanged.** On real corpora with wider rows the planner's choice at very small `ef_search` remains corpus-dependent, as the benchmark report already states. |
| G2-F-02 | A failure while building an execution trace (for example a chunk without an id) broke the answer with a 500 | Trace building is null-safe. A build failure is counted in `rag.trace.failed` and never reaches the response. |
| G2-F-05 | CI run 49040476344: the egress guard caught database-free (hermetic) test contexts resolving the placeholder database host, from the async trace writer opening a connection, and `TraceCaptureGuard` resolving names | The writer stores through a `TraceStore`; with the placeholder datasource only, test support substitutes in-memory trace and audit stores (database ITs keep the JDBC stores, asserted). `TraceCaptureGuard` accepts only `localhost` or loopback IP literals and resolves nothing. The guard was not widened. |
