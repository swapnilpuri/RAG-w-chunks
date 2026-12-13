# ADR-0004: API contract conventions (OpenAPI-first)

- **Status:** Proposed for detailed architecture approval at G2 (AC-M2-01). It extends HD-06 (typed errors, deterministic abstention, additive v1 contract, sanitised errors), which is approved.
- **Date:** 2026-12-12
- **Requirements:** FR-CHAT-001/002/003/005/009, FR-RET-020, NFR-OBS-001. Roadmap M2 scope "OpenAPI-first contracts", "contract conventions (versioning, problem details)".

## Decision

1. **The OpenAPI documents are the contract.** Every public route of a service is described in `docs/api/<service>-<version>.openapi.yaml` before or in the same commit as its implementation. A contract test (`OpenApiContractTest`) fails the build when:
   - a controller route is not in the document;
   - a documented route has no controller;
   - a documented response property is missing from a recorded response.
2. **Versioning.**
   - `/api/rag/v1` stays additive: existing routes and fields keep their names and types (HD-06).
   - New capabilities that do not fit an existing resource are added as **new v1 resources**, for example `/api/rag/v1/strategies`, `/api/rag/v1/traces/{traceId}` and `/api/rag/v1/chunks/{chunkId}/span`.
   - `/api/rag/v2` is introduced only for a breaking change, by a separate ADR. None is needed for G2.
3. **Errors.** RFC 9457 (formerly 7807) `application/problem+json` with a stable `errorCode` from `RagErrorCode`, the `correlationId` and the `traceId`. Provider and exception messages are never returned (HD-06, SEC-009). New codes are added to the enum and to the OpenAPI `errorCode` list in the same commit.
4. **Identifiers in headers.**
   - `X-Correlation-Id` keeps its M1.4 semantics.
   - W3C **`traceparent`** is accepted and returned on every response.
   - The response body carries `traceId` (additive). The UI shows it and the Trace Explorer resolves it (ADR-0006).
5. **Streaming.** `text/event-stream` on `POST /api/rag/v1/ask/stream`. Events:
   - `meta` (strategy, config version, trace id);
   - `token` (text delta);
   - `citations` (final citation list);
   - `done` (status, timings, usage);
   - `error` (problem detail).

   One event type per SSE `event:` line. The final `done` or `error` is always sent before the stream closes.

   *As implemented (M3.1):* `done` carries status, strategyId, processingTimeMs and timeToFirstTokenMs; provider usage is in the trace and the usage ledger rather than in the event. Tokens are the provider's deltas, passed on inside the provider gateway (timeouts, circuit breaker and budgets unchanged). A client that disconnects stops receiving events; the answer still completes, because the provider call has already started. An abstention is sent as one `token`. `StreamingApiTest` checks the event order, the failure event and the `rag.query.ttft` sample. A request that fails validation is answered with a plain 400 problem before any event is sent.
6. **Collections.** List resources return `{ "items": [...], "nextCursor": null | string }`. G2 lists are bounded and need no paging, so `nextCursor` is `null`, but the shape is fixed now.
7. **Authorization is part of the contract.** Every operation declares its security requirement and the role or KB permission it needs (`x-rag-permission`). The endpoint-inventory security test (NFR-SEC-001) reads the same inventory.

## Consequences

The contract test turns "documented" into "verified" (AC-M2-02). The OpenAPI file of record grows with M3.1/M3.2 resources.

## Alternatives considered

- **Code-first generated OpenAPI (springdoc).** Needs a new dependency, and it would make the contract describe whatever the code does.
- **`/api/rag/v2` for M3.1.** Nothing in M3.1 is breaking.
