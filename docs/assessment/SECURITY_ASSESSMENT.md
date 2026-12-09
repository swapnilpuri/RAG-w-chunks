# Security Assessment

> **Status:** M0 deliverable — PROPOSED, pending human review. Scope: source, configuration, dependencies, git history and local runtime behaviour of the baseline. Not a penetration test. Finding details: [FINDINGS_REGISTER.md](FINDINGS_REGISTER.md).

## 1. Summary

| ID | Severity | Title | Verification | Milestone |
|---|---|---|---|---|
| SEC-001 | High | No authentication, authorization or rate limiting on any endpoint (cost-abuse exposure) | Runtime | M1.4 |
| SEC-002 | High | Unauthenticated debug endpoints expose internals, document content and a write path | Runtime (`/api/debug/config` → 200) | M1.1 (moved from M1.4, HD-15) |
| SEC-004 | High | Known-vulnerable dependencies (Java and npm); milestone Spring AI in use | Runtime (OSV, npm audit) | M1.4 |
| SEC-003 | Medium | User queries and document content logged by default | Static | M1.4 |
| SEC-005 | Medium | Untrusted file ingestion without size, type or decompression safeguards | Static | M1.4 |
| SEC-006 | Medium | Secret and configuration hygiene (default DB credentials, DB port on all interfaces, API key in URL) | Static | M1.4 |
| SEC-007 | Medium | Third-party PDFs in repository; absolute local paths stored in metadata | Runtime (path stored) + static | M1.4 |
| SEC-008 | Medium | Prompt-injection exposure (direct and indirect) | Static | M3.1 |
| SEC-009 | Medium | Raw exception and provider messages returned to clients | Runtime (chat outage → 500 with message) | M1.3 |
| SEC-010 | Low | CORS hard-coded to one dev origin and one endpoint | Runtime | M1.4 |

Related: DEF-013/DEF-014 (error masking and extra paid calls) are cost and integrity issues as well as correctness issues.

## 2. Threat model (baseline)

| Asset | Threat | Current control | Gap |
|---|---|---|---|
| Gemini API key / budget | Anyone who can reach the demorag port (8081) triggers paid embedding + chat calls; failures cause an extra call (DEF-014) | None | SEC-001, DEF-014 |
| Document content | Read through `/api/debug/search` without credentials; logged at DEBUG | None | SEC-002, SEC-003 |
| Corpus integrity | Injected via `/api/debug/add-test-document`; any file dropped into `input/` | File-system access only | SEC-002, SEC-005 |
| Database | Default credentials; compose publishes 5432 on all interfaces | Local machine only | SEC-006 |
| Model behaviour | Prompt injection in user query or in document text | System prompt only | SEC-008 |
| Host | Decompression bombs / huge files in DOCX/XLSX (POI) and PDFs | None | SEC-005, PERF-003 |
| Repository | Committed third-party content; local paths and personal info in stored metadata | None | SEC-007 |

## 3. Secrets review

| Check | Result |
|---|---|
| `.env` files | Present locally, git-ignored, values not read. |
| `.env.example` (untracked) | Placeholders only. |
| Git history scan for API-key-shaped strings (`AIza…`, `key=`) | None found. |
| API key transport | Sent as `?key=` URL query parameter by the ingestion `EmbeddingService` — can appear in proxy/access logs (SEC-006). Prefer the `x-goog-api-key` header. |
| Default credentials | `docker-compose.yaml` and properties defaults (SEC-006). |

## 4. Dependency vulnerabilities

**Java** (OSV.dev, 269 resolved artifacts, 26 with advisories — `evidence/logs/osv-java.txt`). Largest groups: `tomcat-embed-core` 10.1.46 (20 advisories), `spring-webmvc` 6.2.11 (13), `jackson-databind` 2.19.2 (12), Spring AI 1.1.0-M3 modules (milestone build; 5 advisories across 3 modules), `commons-compress` 1.24.0, `poi-ooxml` 5.2.5, `camel-support` 4.2.0, `postgresql` 42.7.7, `logback-core` 1.5.18. Also a stray `poi-ooxml-schemas` 4.1.2 alongside POI 5.2.5 (ARCH-002).

**npm** (chat-ui, `npm audit`): 57 — 4 critical (cross-spawn, piscina, proxy-addr, tar), 36 high (including `@angular/core` 20.3.6), 16 moderate, 1 low. Most are build-time/dev-server dependencies; `@angular/core` is runtime.

Severity of individual advisories was not triaged for exploitability in M0. Upgrades require HD-08.

## 5. Runtime observations (harness, disposable environment)

- `GET /api/debug/config` → 200 without credentials.
- `GET /actuator/health` → 404 (actuator not exposed; `/api/rag/v1/health` returns a static value).
- CORS: POST from `http://localhost:4200` allowed; GET `ask-enhanced` cross-origin → 403; other origins → 403.
- Chat-model failure → HTTP 500 whose body contains the provider exception message (SEC-009).
- Embedding failure → HTTP 200 with a normal-looking "no information" answer (DEF-013).

## 6. Recommended minimum boundary for M1.4

1. Remove or profile-gate debug endpoints (`@Profile("dev")` + authentication).
2. Add an API key or OAuth2 resource-server check on `/api/rag/**`, plus a per-client rate limit and a daily cost budget (pulls part of M18 forward; full identity in M3.2, HD-11).
3. Stop logging query and document text at default levels; disable `show-sql`.
4. File safeguards: max size, extension + magic-byte check, POI zip-bomb limits, PDF page limit.
5. Move the API key to a header; bind DB to 127.0.0.1; no default passwords.
6. Upgrade dependencies within the Spring Boot 3.5.x line and to Spring AI GA (HD-08); add OSV/npm audit to CI.
7. Store document paths relative to the knowledge base; decide on third-party PDFs (HD-03).
