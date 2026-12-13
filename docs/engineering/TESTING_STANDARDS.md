# Testing standards

Status: M2 deliverable (AC-M2-02). The lanes below are the ones CI runs inside the required check `Build and test (JDK 21, root reactor)`.

## 1. Lanes

| Lane | What | Where | Rules |
|---|---|---|---|
| Unit (hermetic) | `*Test` classes in every module | Root reactor `clean verify`, offline, `--network none`, JDK 21 container | No database, no network, no `.env`. Spring contexts use `@HermeticSpringBootTest`. The provider egress guard is active (`HERMETIC-EGRESS-DENIED`). Zero skipped tests (`check-test-evidence.py`). |
| Database integration | `*IT` classes, `db-it` profile | `scripts/ci/run-db-integration-tests.sh`: an internal Docker network and disposable pgvector fixtures by digest | Fresh random credentials. Never a protected database or volume (AC-M1.1-07). Every participating module must run ≥ 1 IT and skip none. Required suites are listed in the evidence check. |
| Contract | `OpenApiDocumentTest`, `OpenApiContractTest`, `RagApiContractTest`, serialization compatibility tests | Unit lane | Existing v1 fields never change type or name (HD-06). |
| Frontend unit | Angular specs (Karma, headless Chrome) | Frontend lane | No spec is deleted or skipped. A superseded assertion is recorded, not dropped. |
| E2E + accessibility | `scripts/ci/chat-ui-e2e.mjs` against the production build with a mocked API | Frontend lane | Each implemented screen route is visited. axe: 0 critical violations. The seeded-violation self-test must fail. |
| Smoke | Compose database smoke test, README smoke | Required job | Disposable Compose project only. |
| Baseline evaluation | `BaselineRunner` on synthetic dataset v1 | Unit lane (deterministic) and DB lane (end to end) | Zero provider calls, asserted. Deterministic retrieval metrics are reproduced exactly (AC-M3.1-06). |
| Authorization probing | `AuthorizationProbingIT` | DB lane | 100 probes per strategy. 0 unauthorized chunks in responses, citations, traces and the inspector (AC-M3.2-01). |

## 2. Rules

1. **Never weaken a test to get green.** Deleting, skipping (`@Disabled`, `xit`, `assumeTrue` on CI), loosening an assertion or widening a tolerance needs a recorded reason in the milestone record. A security, isolation or contract test needs owner approval for any of these.
2. **Negative controls.** Every gate script has a self-test with seeded failures, and gate self-tests are mutation-checked (lesson from REV-G1-03).
3. **Determinism.** Inject `Clock`. Seed every random source. Results are ordered by an explicit total order, never by hash order.
4. **No real providers** (HD-16). Deterministic doubles. A test that could reach a provider host fails through the egress guard.
5. **Fixtures.** Synthetic only. Documents are built in code (`OoxmlFixtures`, POI writers) or taken from `synthetic-data/`.
6. **Naming.** `<Subject>Test` for the unit lane; `<Subject>IT` for the DB lane. Test method names state the behaviour (`rejectsBlankQuery`).
7. **Coverage.** Target ≥ 70% line coverage for `rag-core` and the service packages `service`, `registry`, `trace`, `access` and `evaluation` (NFR-TST-002, proposed value). Enforced by JaCoCo once DR-G2-QA approves the plugin version. Until then it is measured only where possible and reported as PARTIAL.

## 3. What a new feature must add

- Unit tests for logic and validation bounds.
- A contract update in the OpenAPI document and the contract test.
- A DB-lane test for every new statement that touches the database, including the access-scope predicate.
- A UI spec plus an E2E route for every new screen.
- A negative test for every new refusal path (401, 403, 429, 400).
