# Milestone Acceptance Matrix

> **Status:** M0 deliverable — M0/M0.1 conditionally accepted 2026-12-09; reconciled with the approved decisions (HD-01, HD-02, HD-04, HD-07, HD-15, ND-1..ND-3) in M0 baseline step 1 (see [M0_RECONCILIATION_REPORT.md §13](../milestones/M0/M0_RECONCILIATION_REPORT.md#13-post-acceptance-reconciliation-baseline-step-1)). Generated from the JSON/CSV source registers; edit those and regenerate rather than editing tables by hand.
> **Baseline:** branch `cleanup/blog-prep` @ `cc3a174` + uncommitted working tree (see BUILD_AND_TEST_BASELINE.md).

Milestone-level acceptance criteria. Requirement-level criteria (`AC-FR-*`) are listed in FUNCTIONAL_REQUIREMENTS.md and the traceability matrix. Status vocabulary: PASS, FAIL, PARTIAL, BLOCKED, NOT_APPLICABLE, NOT_STARTED.

Machine-readable: [acceptance_criteria.json](acceptance_criteria.json).

| ID | Milestone | Criterion | Verification | Status |
|---|---|---|---|---|
| AC-M0 | M0 | AC-M0 checklist in docs/milestones/M0/M0_ACCEPTANCE_CHECKLIST.md | Automated test/CI evidence + review | SEE_M0_CHECKLIST |
| AC-M1 | M1 | All M1.x acceptance criteria PASS | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.1-01 | M1.1 | `mvn -B clean verify` passes from root on JDK 21; Maven Enforcer `[21,22)` fails fast on any other JDK | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.1-02 | M1.1 | Fresh `docker compose up` initializes schema with 0 errors (Testcontainers test) | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.1-03 | M1.1 | Explicit adoption of an existing DB only after conformance check and verified backup: on fixtures built from legacy init.sql variants V0a/V0b, adoption causes no data loss (row counts and content checksums equal); no permanent baselineOnMigrate | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.1-04 | M1.1 | halfvec HNSW candidate query uses the index (EXPLAIN); candidates, top-K and ef_search configurable (ef_search ≥ candidates); exact cosine rerank; recall@k vs exact search reported on generated vectors | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.1-05 | M1.1 | Dimension mismatch fails fast with classified error | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.1-06 | M1.1 | Minimal CI: root reactor build and tests on JDK 21 for every PR and branch, BOM check, no secrets and no provider egress; failure blocks merge | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.1-07 | M1.1 | Legacy schema assessment of the preserved volume is read-only and documented (schema, dimension, extension and PG versions, row counts); verified pg_dump backup restore-tested in a disposable container before any adoption; no write to the legacy volume without separate approval | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.2-01 | M1.2 | Overlap invariant holds on generated + synthetic corpora (property tests) | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.2-02 | M1.2 | No content loss/duplication (reconstruction test) | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.2-03 | M1.2 | Empty/whitespace/image-only → FAILED with reason; no READY 0-chunk rows | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.2-04 | M1.2 | Identical content detected by hash; policy applied; 0 provider calls on skip | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.2-05 | M1.2 | N files in → N files in archive/failure, 0 left under input/ | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.2-06 | M1.2 | Failure recorded with class; retry idempotent | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.2-07 | M1.2 | Heap bounded for 50 MB text with mocked provider | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.3-01 | M1.3 | 8 error classes map to documented status/code (contract tests) | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.3-02 | M1.3 | 0 LLM calls on NO_EVIDENCE and error paths | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.3-03 | M1.3 | Harness scenario: all top-K matched chunks present before adjacent chunks | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.3-04 | M1.3 | Prompts byte-identical across runs; ≤ token budget | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.3-05 | M1.3 | Enrichment uses one DB query | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.3-06 | M1.3 | v1 contract tests pass (no removed/renamed fields) | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.3-07 | M1.3 | Unit-norm verified at write/query | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.4-01 | M1.1 | /api/debug/** 404 in default profile | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.4-02 | M1.4 | Unauthenticated → 401 when security enabled; 429 on rate limit | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.4-03 | M1.4 | No applicable Critical/High advisories (triage record) | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.4-04 | M1.1 | Tests pass without .env and with network egress to providers blocked | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.4-05 | M1.4 | Angular tests pass headless; axe: 0 critical | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.4-06 | M1.4 | CI covers all modules + frontend and blocks on failure | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.4-07 | M1.4 | README commands verified by CI smoke | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.4-08 | M1.4 | Mandatory minimum health and operational metrics (ARCH-004a): liveness/readiness with DB check (readiness DOWN on DB outage), request count, error count and latency metrics exported for both services | Automated test/CI evidence + review | NOT_STARTED |
| AC-M2-01 | M2 | ADRs approved for listed decisions | Automated test/CI evidence + review | NOT_STARTED |
| AC-M2-02 | M2 | Standards documents merged and referenced | Automated test/CI evidence + review | NOT_STARTED |
| AC-M2-03 | M2 | Threat model reviewed | Automated test/CI evidence + review | NOT_STARTED |
| AC-M3 | M3 | All M3.x acceptance criteria PASS | Automated test/CI evidence + review | NOT_STARTED |
| AC-M3.1-01 | M3.1 | Baseline report for both strategies with CIs, zero paid calls in retrieval-only mode | Automated test/CI evidence + review | NOT_STARTED |
| AC-M3.1-02 | M3.1 | P50/P95/P99 latency, error-class and token/cost metrics exported | Automated test/CI evidence + review | NOT_STARTED |
| AC-M3.1-03 | M3.1 | One trace id spans UI→API→DB→provider | Automated test/CI evidence + review | NOT_STARTED |
| AC-M3.1-04 | M3.1 | 100% of citations resolve to stored spans | Automated test/CI evidence + review | NOT_STARTED |
| AC-M3.1-05 | M3.1 | Health DOWN within 10 s of DB outage | Automated test/CI evidence + review | NOT_STARTED |
| AC-M3.2-01 | M3.2 | 0 unauthorized chunks in probing suite | Automated test/CI evidence + review | NOT_STARTED |
| AC-M3.2-02 | M3.2 | OIDC login E2E | Automated test/CI evidence + review | NOT_STARTED |
| AC-M3.2-03 | M3.2 | Existing data assigned to default KB without loss | Automated test/CI evidence + review | NOT_STARTED |
| AC-M4 | M4 | All M4.x AC PASS | Automated test/CI evidence + review | NOT_STARTED |
| AC-M4.1-01 | M4.1 | Metric fixtures match hand-computed values exactly | Automated test/CI evidence + review | NOT_STARTED |
| AC-M4.1-02 | M4.1 | Re-run reproduces identical deterministic metrics | Automated test/CI evidence + review | NOT_STARTED |
| AC-M4.1-03 | M4.1 | CI regression check blocks a seeded regression | Automated test/CI evidence + review | NOT_STARTED |
| AC-M4.1-04 | M4.1 | Failed gate produces report only (no automatic actions) | Automated test/CI evidence + review | NOT_STARTED |
| AC-M4.2-01 | M4.2 | Judge-human κ ≥ approved threshold per judged metric | Automated test/CI evidence + review | NOT_STARTED |
| AC-M4.2-02 | M4.2 | Repeated-run variance reported | Automated test/CI evidence + review | NOT_STARTED |
| AC-M4.2-03 | M4.2 | Security gate active in CI | Automated test/CI evidence + review | NOT_STARTED |
| AC-M5-01 | M5 | Each taxonomy category ≥ approved count | Automated test/CI evidence + review | NOT_STARTED |
| AC-M5-02 | M5 | Holdout inaccessible to experiment jobs (test) | Automated test/CI evidence + review | NOT_STARTED |
| AC-M5-03 | M5 | κ reported per annotation batch | Automated test/CI evidence + review | NOT_STARTED |
| AC-M6 | M6 | All M6.x AC PASS | Automated test/CI evidence + review | NOT_STARTED |
| AC-M6.1-01 | M6.1 | Versioning, deletion and reprocess integration tests | Automated test/CI evidence + review | NOT_STARTED |
| AC-M6.1-02 | M6.1 | 0 orphans in consistency job | Automated test/CI evidence + review | NOT_STARTED |
| AC-M6.1-03 | M6.1 | Baseline metrics not regressed beyond threshold | Automated test/CI evidence + review | NOT_STARTED |
| AC-M6.2-01 | M6.2 | ≥ 4 strategies selectable via profile | Automated test/CI evidence + review | NOT_STARTED |
| AC-M6.2-02 | M6.2 | Comparison report with CIs | Automated test/CI evidence + review | NOT_STARTED |
| AC-M6.3-01 | M6.3 | OCR CER ≤ approved | Automated test/CI evidence + review | NOT_STARTED |
| AC-M6.3-02 | M6.3 | Heap bound for large XLSX | Automated test/CI evidence + review | NOT_STARTED |
| AC-M7-01 | M7 | Local-only profile end-to-end with 0 cloud calls | Automated test/CI evidence + review | NOT_STARTED |
| AC-M7-02 | M7 | Blue/green switch + rollback drill | Automated test/CI evidence + review | NOT_STARTED |
| AC-M7-03 | M7 | ANN recall ≥ approved | Automated test/CI evidence + review | NOT_STARTED |
| AC-M8-01 | M8 | BM25 matches reference on fixtures | Automated test/CI evidence + review | NOT_STARTED |
| AC-M8-02 | M8 | Evaluation report with CIs | Automated test/CI evidence + review | NOT_STARTED |
| AC-M9-01 | M9 | Each stage toggleable and evaluated | Automated test/CI evidence + review | NOT_STARTED |
| AC-M9-02 | M9 | Latency/cost within budgets | Automated test/CI evidence + review | NOT_STARTED |
| AC-M10 | M10 | All M10.x AC PASS | Automated test/CI evidence + review | NOT_STARTED |
| AC-M10.1-01 | M10.1 | 100% facts with provenance | Automated test/CI evidence + review | NOT_STARTED |
| AC-M10.1-02 | M10.1 | Extraction metrics reported | Automated test/CI evidence + review | NOT_STARTED |
| AC-M10.2-01 | M10.2 | Consistency report per build | Automated test/CI evidence + review | NOT_STARTED |
| AC-M10.2-02 | M10.2 | Incremental update removes sole-provenance facts | Automated test/CI evidence + review | NOT_STARTED |
| AC-M11-01 | M11 | Graph strategies evaluated with CIs | Automated test/CI evidence + review | NOT_STARTED |
| AC-M11-02 | M11 | 0 write executions via text-to-Cypher | Automated test/CI evidence + review | NOT_STARTED |
| AC-M12-01 | M12 | Hybrid graph-vector evaluated vs components | Automated test/CI evidence + review | NOT_STARTED |
| AC-M13-01 | M13 | Bounds enforced | Automated test/CI evidence + review | NOT_STARTED |
| AC-M13-02 | M13 | Quality/cost trade-off reported | Automated test/CI evidence + review | NOT_STARTED |
| AC-M14-01 | M14 | Limits enforced | Automated test/CI evidence + review | NOT_STARTED |
| AC-M14-02 | M14 | Every step traced | Automated test/CI evidence + review | NOT_STARTED |
| AC-M15-01 | M15 | Promotion blocked without gate + approval | Automated test/CI evidence + review | NOT_STARTED |
| AC-M15-02 | M15 | Rollback drill | Automated test/CI evidence + review | NOT_STARTED |
| AC-M16-01 | M16 | Each trigger type exercised | Automated test/CI evidence + review | NOT_STARTED |
| AC-M16-02 | M16 | Promotion impossible without approval | Automated test/CI evidence + review | NOT_STARTED |
| AC-M17-01 | M17 | Alerts fire on injected breach | Automated test/CI evidence + review | NOT_STARTED |
| AC-M17-02 | M17 | Feedback→dataset workflow exercised | Automated test/CI evidence + review | NOT_STARTED |
| AC-M18-01 | M18 | Pen test High findings closed | Automated test/CI evidence + review | NOT_STARTED |
| AC-M18-02 | M18 | Restore drill meets RPO/RTO | Automated test/CI evidence + review | NOT_STARTED |
| AC-M19-01 | M19 | UAT sign-off | Automated test/CI evidence + review | NOT_STARTED |
| AC-M19-02 | M19 | Canary + rollback rehearsed | Automated test/CI evidence + review | NOT_STARTED |
| AC-M1.3-08 | M1.3 | Spring Boot patch and Spring AI GA upgrade (SEC-004a) is merged first in M1.3 with the full M1.1 regression suite green, before other M1.3 changes | Automated test/CI evidence + review | NOT_STARTED |
| AC-M3.1-06 | M3.1 | Reproducible baseline measurements: retrieval and generation baselines recorded with pinned dataset, configuration, prompt and model versions; a re-run reproduces deterministic retrieval metrics exactly and generation metrics within a documented tolerance (generation runs only under approved model-call budget, HD-16) | Automated test/CI evidence + review | NOT_STARTED |
