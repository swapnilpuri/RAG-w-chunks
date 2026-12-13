# Security architecture

Status: M2 deliverable (roadmap M2 "security architecture (authN/Z design for M3.2)"). Threats and their mitigations are in [THREAT_MODEL.md](THREAT_MODEL.md).

## 1. Trust boundaries

| # | Boundary | Crossing |
|---|---|---|
| TB1 | Browser ↔ query API (`127.0.0.1:8081`) | HTTP. API key (HD-11a) today; OIDC bearer after DR-G2-HD11B. CORS allow-list of exact origins (`rag.cors.allowed-origins`): `/ask` keeps its accepted mapping; the Studio mapping for the other `/api/rag/v1/**` endpoints allows only GET/POST/PUT/DELETE, the request headers the shell sends (`Content-Type`, `Accept`, `X-API-Key`, `X-Correlation-Id`, `traceparent`) and no credentials (`StudioApiTest`). The Studio keeps a signed-in key in `sessionStorage` only (ADR-0010 §7). |
| TB2 | Query API ↔ PostgreSQL | JDBC as `rag_reader`. Least-privilege grants. Scope predicate on every retrieval statement. |
| TB3 | Ingestion ↔ PostgreSQL | JDBC as `rag_ingest`, under the advisory-lock ownership session. |
| TB4 | Services ↔ model providers | `ProviderGateway` / `TextEmbedder`. Disabled by default (FR-MDL-013). Durable budgets (ADR-0009). No calls in CI (HD-16). |
| TB5 | Input folder ↔ ingestion | `DocumentSafetyInspector` (SEC-005) before any parser. |
| TB6 | Operator ↔ migrations CLI | `rag_schema_owner`. Explicit target guard (HD-04). Never the protected legacy database. |
| TB7 | Retrieved content ↔ prompt | Indirect prompt injection (SEC-008): content is delimited as data, and the system prompt states that instructions inside sources are not followed. |

## 2. Authentication

1. API keys (existing): SHA-256 with a constant-time comparison over all keys, minimum length 24, and the fingerprint as the subject (`apikey:key-xxxxxxxx`).
2. OIDC (blocked on DR-G2-HD11B): a Keycloak realm with RS256 tokens validated by issuer, audience and expiry, and realm roles mapped to `RagRole`. Interactive users log in with Authorization Code + PKCE; service accounts use client credentials (NFR-AUTHN-001).
3. The `dev` profile can disable authentication only on a loopback listener (existing guard).

## 3. Authorization (ADR-0007)

- Roles are read per request from `rag_principal_role`, plus bootstrap administrators from configuration.
- Every route declares `x-rag-permission`. An inventory test asserts that every non-health route is authenticated (NFR-SEC-001) and that admin routes need `ADMIN`.
- Data access is pre-filtered in SQL by readable KBs and denied documents (NFR-DAC-001). There is no post-filtering of retrieved rows.

## 4. Data protection

- Traces are redacted by default (`REDACTED`). `FULL` is dev and loopback only. Retention is purged by a definer function (NFR-PRV-003).
- Logs carry no content or secrets (SEC-003). Problem details are sanitised (SEC-009).
- The audit log is append-only (NFR-AUD-001).

## 5. Abuse and cost controls

- The per-key rate limit and daily call budget stay (process-local, M1.4).
- Durable per-subject and global token and cost budgets (ADR-0009). The query length cap is 4,000 characters, and the prompt budget is enforced end to end (`PromptAssembler`).

## 6. Supply chain

Exact pins (Enforcer); the duplicate-class ban; the OSV Maven gate; the npm audit gate; the gitleaks scan; images by digest in CI; Dependabot alerts enabled (owner).
