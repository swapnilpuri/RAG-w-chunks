# Threat model (STRIDE) — target architecture at G2

Status: M2 deliverable for AC-M2-03 ("Threat model reviewed"). **It has not been reviewed yet.** The review is part of the consolidated G2 independent review and the owner's architecture approval.

- Scope: the containers and boundaries in [SECURITY_ARCHITECTURE.md](SECURITY_ARCHITECTURE.md) §1, as of G2 (M3.1 + M3.2).
- Mitigation status:
  - **E** = exists at the G2 head, with the test named;
  - **P** = planned in a later milestone;
  - **B** = blocked on a named decision.

| ID | STRIDE | Threat | Boundary | Mitigation | Status |
|---|---|---|---|---|---|
| T-01 | Spoofing | Request without credentials reaches the API | TB1 | API-key filter, fail-closed path classification | E — `ApiKeyProtectionTest`, `ApiPathNormalizationEmbeddedServerTest` |
| T-02 | Spoofing | Forged or replayed OIDC token | TB1 | Issuer, audience, expiry and signature validation (resource server) | B — DR-G2-HD11B |
| T-03 | Spoofing | Caller forges a principal or scope through headers or body (`subject`, `kbIds`) | TB1 | Subject only from the authenticator. A requested scope is *intersected* with permitted KBs, never trusted. | E — `AccessScopeResolverTest`, `AuthorizationProbingIT` |
| T-04 | Tampering | SQL injection through query or scope parameters | TB2 | Bound parameters only; scope ids validated against `KnowledgeBaseId` syntax | E — `KnowledgeBaseIdTest`, retrieval contract tests |
| T-05 | Tampering | Registry row rewritten to change a past run's meaning | TB2 | Content-addressed ids; INSERT/SELECT-only grants; no UPDATE path | E — `RegistryGrantsIT` |
| T-06 | Tampering | Audit or trace rows altered or deleted by the query role | TB2 | Append-only grants; retention purge only through the definer function | E — `RegistryGrantsIT` |
| T-07 | Repudiation | Admin denies a role or grant change | TB1/TB2 | `audit_event` with subject, trace id and correlation id for every role, grant and ACL change and every provider enablement | E — `AdminAuditIT` |
| T-08 | Information disclosure | Restricted chunks returned through retrieval (any strategy) | TB2 | SQL pre-filter on readable KBs and denied documents in every statement (ANN, counts, rerank, exact, adjacency) | E — `AuthorizationProbingIT` (100 probes per strategy, 0 leaks) |
| T-09 | Information disclosure | Restricted content leaks through traces, the evidence inspector or citations | TB1 | Traces store only permitted chunk ids. Inspector and span endpoints re-check scope per request. Redaction default. | E — `AuthorizationProbingIT`, `TraceAccessIT`, `TraceRedactionTest` |
| T-10 | Information disclosure | Secrets or content in logs or problem details | TB1 | Log redaction (SEC-003), sanitised problem details (SEC-009) | E — `DefaultProfileLogRedactionTest` |
| T-11 | Information disclosure | Another user's trace read by trace id | TB1 | Trace read requires the same subject or `ADMIN`. Ids are unguessable (128-bit). | E — `TraceAccessIT` |
| T-12 | Information disclosure | Indirect prompt injection makes the model reveal other content | TB7 | Only permitted content is in the prompt (T-08), so there is nothing restricted to reveal. Sources are delimited as data. | E (structural) / P — detection in M13 (SEC-008 residual) |
| T-13 | Denial of service | Request floods or expensive queries | TB1 | Rate limit, query length cap, prompt budget | E — `ApiRateLimitTest` |
| T-14 | Denial of service / cost | Budget exhaustion through many instances or restarts | TB4 | Durable ledger budgets with an advisory-lock reservation | E — `UsageBudgetIT` |
| T-15 | Denial of service | Trace writer backlog blocks requests | TB2 | Bounded asynchronous queue; drop and count on overflow | E — `TraceWriterTest` |
| T-16 | Denial of service | Decompression bombs or oversized files at ingestion | TB5 | `DocumentSafetyInspector` (SEC-005) | E — `IngestionSafetyLimitsTest` |
| T-17 | Elevation of privilege | Non-admin calls admin endpoints | TB1 | `ADMIN` role check per request; endpoint inventory test | E — `AdminAuthorizationTest` |
| T-18 | Elevation of privilege | Role change not effective immediately (stale cache) | TB1 | Roles read per request, no cache | E — `AdminAuditIT` |
| T-19 | Elevation of privilege | `FULL` trace capture or DebugController enabled outside dev | TB1 | Dev profile plus loopback boundary (REV-A-02 runtime exclusion) | E — `TraceCaptureGuardTest`, `DebugEndpoints*` |
| T-20 | Tampering / supply chain | Malicious or vulnerable dependency | Build | Exact pins, advisory gates, secret scan | E — CI gates |
| T-21 | Information disclosure | Protected legacy data accessed by tests or tools | TB6 | Disposable fixtures only; target guard; AC-M1.1-07 OPEN_NOT_AUTHORIZED | E — DB lane topology |

## Residual risks (for the owner)

- **R-1.** Until DR-G2-HD11B, identity is API-key based: there are no interactive user identities, and browser-held keys are client identifiers, not user secrets (M1.4 decision 8).
- **R-2.** The process-local rate limit is per instance. Durable budgets cover cost, not request rate.
- **R-3.** SEC-008 prompt-injection *detection* is not implemented. Only the structural containment (T-08, T-12) is.
- **R-4.** The query service's login keeps the historical name `rag_reader` while gaining append-only operational writes (ADR-0007 §8). A rename is planned for M18.
