# Non-Functional Requirements

> **Status:** M0 deliverable — PROPOSED, pending human review. Generated from the M0 register data; edit the JSON/CSV source registers and regenerate rather than editing tables by hand.
> **Baseline:** branch `cleanup/blog-prep` @ `cc3a174` + uncommitted working tree (see BUILD_AND_TEST_BASELINE.md).

Target class **FIXED** = policy/contract target justified now. **PROPOSED** = numeric target requiring baseline calibration; no existing performance measurement exists (M0 did not run live load tests), so none of these numbers is a measured value.

Machine-readable: [non_functional_requirements.json](non_functional_requirements.json).

| ID | Category | Requirement | Target | Class | Measurement | Milestone | Related findings |
|---|---|---|---|---|---|---|---|
| NFR-SEC-001 | Security | All non-health API endpoints require authentication outside the `dev` profile. | 100% of endpoints covered by security tests | FIXED | Automated endpoint inventory test | M1.4 (API key) / M3.2 (OIDC) | SEC-001 |
| NFR-SEC-002 | Security | No debug/diagnostic endpoint is reachable in non-dev profiles. | 0 reachable | FIXED | Endpoint inventory test | M1.4 | SEC-002 |
| NFR-SEC-003 | Security | Runtime dependencies have no unremediated Critical/High advisories applicable to the deployment. | 0 applicable Critical/High older than 14 days (proposed SLA) | PROPOSED | OSV-Scanner/dependency-check in CI + triage log | M1.4 | SEC-004 |
| NFR-SEC-004 | Security | Secrets are never committed, logged, returned by APIs or placed in URLs. | 0 findings | FIXED | Secret scanning (gitleaks) in CI; log-capture tests | M1.4 | SEC-006 |
| NFR-SEC-005 | Security | Prompt-injection attack success rate on the adversarial suite. | ≤ 5% (proposed) | PROPOSED | Adversarial suite (FR-SYN-006) in gate | M4.2 | SEC-008 |
| NFR-SEC-006 | Security | Text-to-Cypher and any generated query execution is read-only and resource-limited. | 0 write executions in adversarial suite | FIXED | Adversarial tests | M11 | — |
| NFR-PRV-001 | Privacy | Default logs contain no raw queries, document text or personal data. | 0 occurrences in log-capture tests | FIXED | Log-capture test | M1.4 | SEC-003 |
| NFR-PRV-002 | Privacy | Stored metadata uses logical source URIs, not absolute host paths. | 0 absolute paths | FIXED | DB assertion test | M1.4 | SEC-007 |
| NFR-PRV-003 | Privacy | Trace payload capture is configurable with redaction and retention limits. | Redaction on by default | FIXED | Config test | M3.1 | — |
| NFR-AUTHN-001 | Authentication | Interactive users authenticate via OIDC; service accounts via client credentials. | OIDC conformance of login flow | FIXED | E2E login test | M3.2 | SEC-001 |
| NFR-AUTHZ-001 | Authorization | Authorization decisions enforced server-side for every KB/document access including retrieval and evaluation jobs. | 0 unauthorized chunks returned in probing suite | FIXED | Authorization test suite | M3.2 | ARCH-005 |
| NFR-DAC-001 | Document-level access control | Document ACLs are applied before ranking (pre-filtering) so restricted content never enters prompts. | 0 leaks; latency overhead ≤ 10% P95 (proposed) | PROPOSED | Authorization + performance tests | M3.2 | — |
| NFR-TEN-001 | Tenant isolation | Data model carries tenant/KB scope on every row to allow future multi-tenancy. | 100% of content tables scoped | FIXED | Schema lint | M3.2 | ARCH-005 |
| NFR-REL-001 | Reliability | Classified error responses for every failure class; no technical failure returned as an abstention. | 100% of error-class tests pass | FIXED | Contract tests | M1.3 | DEF-013 |
| NFR-REL-002 | Reliability | Provider calls use timeouts, retries with exponential backoff+jitter and circuit breakers. | Timeout ≤ configured + 1 s | FIXED | Fault-injection tests | M1.3 | PERF-004 |
| NFR-REL-003 | Reliability | Ingestion is idempotent: retrying a job never duplicates chunks. | 0 duplicates in retry tests | FIXED | Integration tests | M1.2 | DEF-012 |
| NFR-AVL-001 | Availability | Query API availability in the target deployment. | ≥ 99.5% monthly (proposed) | PROPOSED | Uptime probe | M19 | — |
| NFR-PERF-001 | Performance | Retrieval latency (excluding generation) for top-10 on the reference corpus. | P95 ≤ 300 ms at 100k chunks (proposed) | PROPOSED | Load test with Gatling/k6 | M3.1 baseline / M7 | DEF-002, PERF-002 |
| NFR-PERF-002 | Performance | End-to-end answer latency with the default cloud model. | P95 ≤ 8 s; TTFT P95 ≤ 2 s with streaming (proposed) | PROPOSED | Load test + traces | M3.1 | PERF-004 |
| NFR-PERF-003 | Performance | Ingestion throughput with batch embeddings. | ≥ 20 chunks/s per worker with mocked provider (proposed) | PROPOSED | Benchmark | M7 | PERF-001 |
| NFR-SCL-001 | Scalability | Corpus scale supported by a single PostgreSQL node with ANN index. | ≥ 1M chunks at NFR-PERF-001 latency (proposed) | PROPOSED | Scale benchmark | M7 | DEF-002 |
| NFR-SCL-002 | Scalability | Stateless API instances scale horizontally. | Linear throughput to 4 instances ±20% (proposed) | PROPOSED | Load test | M18 | — |
| NFR-MNT-001 | Maintainability | Static analysis and formatting enforced in CI; no new High issues. | 0 new High issues | FIXED | Sonar/SpotBugs/ESLint | M2 | ARCH-002 |
| NFR-MNT-002 | Maintainability | Architecture decisions recorded as ADRs. | 1 ADR per significant decision | FIXED | Review checklist | M2 | DOC-002 |
| NFR-EXT-001 | Extensibility | New retrieval strategy, provider adapter or metric added without modifying core orchestration code. | Demonstrated by one sample extension per SPI | FIXED | Architecture test | M3.1 / M7 | ARCH-003 |
| NFR-TST-001 | Testability | Every pipeline stage runnable with deterministic fakes; CI makes zero paid provider calls. | 0 outbound provider calls in CI (network-deny) | FIXED | CI network policy | M1.4 | TEST-003, SEC-006 |
| NFR-TST-002 | Testability | Line coverage for core modules. | ≥ 70% (proposed; set in M2) | PROPOSED | JaCoCo | M2 | TEST-002 |
| NFR-ACC-001 | Accessibility | UI conforms to WCAG 2.2 AA. | 0 critical/serious axe violations; keyboard-only flows pass | FIXED | axe-core in CI + manual audit | M1.4 (chat) / each UI milestone | DEF-022 |
| NFR-AUD-001 | Auditability | Audit events for ingestion, deletion, permission, promotion and cloud-usage authorization changes. | 100% of listed actions audited | FIXED | Audit tests | M3.2 / M18 | — |
| NFR-OBS-001 | Observability | Every request has a correlation/trace id propagated to logs and traces. | 100% of requests | FIXED | Trace tests | M3.1 | ARCH-004 |
| NFR-OBS-002 | Observability | Golden-signal metrics (latency, traffic, errors, saturation) exported for API and ingestion. | Exported and dashboarded | FIXED | Dashboard review | M3.1 | ARCH-004 |
| NFR-CON-001 | Data consistency | Chunks, embeddings, index and graph facts reference the same document version; no orphan rows. | 0 orphans in consistency check | FIXED | Scheduled consistency job | M6.1 | DEF-010 |
| NFR-CON-002 | Data consistency | Single schema migration history (Flyway) for all environments. | 100% of schema changes via migrations | FIXED | CI migration test | M1.1 | ARCH-001 |
| NFR-RET-001 | Data retention | Configurable retention for traces, logs, feedback and deleted document versions. | Policies documented and enforced | FIXED | Retention job tests | M18 | — |
| NFR-BCK-001 | Backup and recovery | Database and object storage backups with tested restore. | RPO ≤ 24 h, RTO ≤ 4 h (proposed) | PROPOSED | Restore drill | M18 | — |
| NFR-DR-001 | Disaster recovery | Documented DR procedure for the production deployment. | DR drill passes once per release (proposed) | PROPOSED | Drill record | M19 | — |
| NFR-PORT-001 | Deployment portability | Runs locally via Docker Compose and in Kubernetes via Helm with the same images. | Both paths pass smoke tests | FIXED | CI smoke | M1.1 (compose) / M18 (Helm) | ARCH-001 |
| NFR-RES-001 | Resource utilization | Ingestion heap bounded independent of document size for text formats. | Peak heap ≤ 512 MB for 50 MB text (proposed) | PROPOSED | Benchmark | M1.2 / M6.3 | DEF-008, PERF-003 |
| NFR-COST-001 | Cost management | Per-request and per-period token/cost budgets enforced; cost per query reported. | Budget breaches blocked; cost tracked for 100% of calls | FIXED | Budget tests + metrics | M3.1 | SEC-001, DEF-014 |
| NFR-PIND-001 | Model provider independence | Switching providers for any role requires configuration only. | Demonstrated for generation + embedding | FIXED | Contract tests | M7 | ARCH-003 |
| NFR-COMP-001 | API backward compatibility | Existing v1 endpoints and fields preserved; changes additive; breaking changes only in a new version with deprecation notice. | 0 breaking changes to v1 (contract tests) | FIXED | Recorded-response contract tests | M1.3 onward | DEF-019 |
| NFR-REPRO-001 | Reproducibility | Deterministic evaluation runs reproduce identical metrics from a snapshot; stochastic runs report variance. | Identical for deterministic; CI width reported for stochastic | FIXED | Re-run test | M4.1 | — |
| NFR-REPRO-002 | Reproducibility | Builds are reproducible across supported JDKs and pinned images. | Enforcer + pinned digests | FIXED | CI | M1.1 | DEF-003, ARCH-001 |

Categories covered (26): API backward compatibility, Accessibility, Auditability, Authentication, Authorization, Availability, Backup and recovery, Cost management, Data consistency, Data retention, Deployment portability, Disaster recovery, Document-level access control, Extensibility, Maintainability, Model provider independence, Observability, Performance, Privacy, Reliability, Reproducibility, Resource utilization, Scalability, Security, Tenant isolation, Testability.
