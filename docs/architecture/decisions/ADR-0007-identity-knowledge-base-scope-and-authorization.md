# ADR-0007: Identity, knowledge-base scope and authorization

- **Status:** Proposed for detailed architecture approval at G2 (AC-M2-01).
  - HD-11b's direction (Keycloak OIDC, a dev realm in Compose, a Spring Security resource server) was approved in the consolidated architecture session.
  - **The exact dependency targets are NOT approved:** `spring-boot-starter-oauth2-resource-server` and the Keycloak image. They are proposed in DR-G2-HD11B. This ADR separates the work that needs them from the work that does not.
- **Date:** 2026-12-12
- **Requirements / findings:** ARCH-005, FR-KB-019, FR-RET-021, FR-ADM-001, FR-ADM-002, NFR-SEC-001, NFR-AUTHN-001, NFR-AUTHZ-001, NFR-DAC-001, NFR-TEN-001, NFR-AUD-001, AC-M3.2-01/02/03. M1.4 deviation 3.1 (servlet-filter security until M3.2 OIDC) is accepted.

## Decision

1. **One principal abstraction.** The rest of the application only sees `RagPrincipal(subject, roles, authMethod)` through `RagPrincipalContext`. Two authenticators produce it:
   - **API key** (exists, HD-11a). The subject is `apikey:<fingerprint>`; the fingerprint is already computed by `ApiKeyFilter`. Service accounts use this.
   - **OIDC bearer token** (Keycloak). The subject is `oidc:<sub>` and the roles come from the realm roles claim. **It is blocked on DR-G2-HD11B.** NFR-AUTHN-001 and AC-M3.2-02 stay OPEN until it is implemented.
   - In the loopback-only `dev` profile with security disabled, the subject is `anonymous` (existing behaviour).
2. **Roles** (`RagRole`):
   - `READER`: query permitted KBs.
   - `KB_EDITOR`: manage the documents of permitted KBs (M6.1).
   - `EVALUATOR`: run evaluations (M4).
   - `ADMIN`: manage roles and grants, read audit, read registries.

   Role assignments live in `rag_principal_role`. Every authenticated principal has `READER`. Bootstrap administrators come from `rag.access.bootstrap-admins`, a list of subjects, so the first grant can be made without database access.

   **Assignments are read per request**, with no cache. A role change takes effect on the next request (FR-ADM-002) and is audited.
3. **Scope model** (migration V5, NFR-TEN-001):
   - `knowledge_base` (id, name, visibility `OPEN` | `RESTRICTED`, created_at, created_by).
   - `kb_grant` (kb_id, subject, permission `READ` | `WRITE`).
   - `document_acl` (document_id, subject): document-level restriction. When a document has any row, only the listed subjects can see it, and they still need KB access too (FR-KB-019).
   - `document_master.kb_id` and **`document_chunks.kb_id`** are NOT NULL, with a foreign key to `knowledge_base`.
   - A **default knowledge base** `kb-default` (visibility `OPEN`) is created by the migration, and **every existing row is assigned to it in the same transaction** (AC-M3.2-03). The migration verifies that the row counts and the content checksums are unchanged.
4. **Pre-filtering, before ranking (NFR-DAC-001).** Before any retrieval, `AccessScopeResolver` computes the principal's **readable KB ids**: open KBs plus granted KBs, intersected with the requested scope. It ignores requested KBs that do not exist or are not permitted.

   Every retrieval statement then carries the same scope predicate:
   - `dc.kb_id = ANY(:kbs)`;
   - and the document has no ACL row, or has one for `:subject`.

   The predicate covers the ANN candidates (with pgvector's iterative index scan), the usable-row counts, the rerank, the exact fallback, the adjacency statement and the single-chunk lookup. The document-ACL check is an inline subquery, so it reads the **same snapshot** as the search. A pre-computed list of denied documents could go stale between being computed and being used.

   Restricted content can therefore never enter a candidate list, the context or a prompt, and the trace stores only ids of permitted chunks. An empty scope returns `NO_EVIDENCE` without touching the vector index. The legacy method signatures (no subject) use the default KB and an empty subject, so ACL-restricted documents are never visible through them.
5. **Every strategy goes through the same executor** (ADR-0005), so FR-RET-021 holds for every registered strategy. The probing suite (§7) runs once per strategy.
6. **Audit (NFR-AUD-001).**
   - `audit_event` is append-only (id, time, subject, action, target, outcome, correlation id, trace id, details JSON with no content).
   - Writers: role and grant changes, document-ACL changes, cloud-provider enablement (already logged as WARN since M1.4, now also persisted), and authorization denials on admin endpoints.
   - The query role has INSERT only, and the table has no UPDATE or DELETE grant.
   - *As implemented (M3.2):* the admin API is `/api/rag/v1/admin` (roles, knowledge-base grants, document ACLs, audit read). ADMIN is checked on every request from the database, so a change applies to the next request (T-18). A change and its `SUCCEEDED` entry are written in one transaction. A refusal is a 403 `FORBIDDEN` with a `DENIED` entry, and a change refused by the database (missing knowledge base or document) has a `FAILED` entry. `AdminAuthorizationTest` fixes the endpoint inventory and checks the refusal of each endpoint (T-17). `AdminAuditIT` checks the entries, the effect on the next request and that the query role can neither update nor delete an entry. The persisted audit of cloud-provider enablement at startup is not implemented yet: it is still the M1.4 WARN log line.
7. **Probing suite (AC-M3.2-01).** A disposable-database test seeds two KBs, a restricted document and principals with different grants. It runs **100 probing queries per strategy**, including adversarial ones:
   - queries quoting restricted text verbatim;
   - KB ids the principal lacks;
   - forged scope parameters;
   - prompt-injection text that asks for other KBs.

   It asserts **0 unauthorized chunks** in responses, citations, traces and the evidence inspector.
8. **Database roles.** The query service keeps its `rag_reader` login, the M1.1 bootstrap role:
   - V4/V5 grant it INSERT on the append-only operational tables (`rag_trace*`, `rag_usage_ledger`, `audit_event`) and on the registries;
   - INSERT and DELETE on `rag_principal_role`, `kb_grant` and `document_acl`, for the admin API;
   - no UPDATE or DELETE on content tables.

   A separate login role is deferred to M18 hardening, because renaming the login touches the accepted bootstrap, Compose and README smoke paths.

## Consequences

- The scope filter is SQL, not post-filtering in Java, so a bug in ranking code cannot leak restricted rows into a prompt.
- Existing clients keep working unchanged: all existing data is in the open default KB.
- When DR-G2-HD11B is approved, the OIDC authenticator is added without changing scope, grants, audit or retrieval code.
