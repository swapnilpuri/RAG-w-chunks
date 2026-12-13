# ADR-0006: Observability, execution traces and health

- **Status:** Proposed for detailed architecture approval at G2 (AC-M2-01).
  - HD-14's direction (OpenTelemetry instrumentation, a local Jaeger in Compose, an in-app RAG step trace store for WF-025) was approved in the consolidated architecture session.
  - **Exact dependency targets for the OTEL exporter and the Jaeger image are NOT approved.** They are proposed in the G2 decision package (DR-G2-HD14).
- **Date:** 2026-12-12
- **Requirements / findings:** ARCH-004, FR-OBS-001/002/005/007/009/010/011/013/014, FR-CHAT-003, FR-CHAT-009, NFR-OBS-001/002, NFR-PRV-003, AC-M3.1-02/03/05.

## Decision

1. **Metrics.** Micrometer with the Prometheus registry, both already present since M1.4. New meters:
   - `rag.query.latency`: timer with a histogram; tags strategy, status. P50/P95/P99 are computed from the buckets (`histogram_quantile`), which aggregate across instances, unlike client-side percentiles.
   - `rag.query.stage.latency`: histogram; tag stage.
   - `rag.query.errors`: tag errorCode, the error class.
   - `rag.query.requests`: throughput.
   - `rag.query.ttft`: time to first token, streaming only.
   - `rag.usage.tokens`: tags direction, model.
   - `rag.usage.cost`: tag model; a price-table version tag.
   - `rag.budget.rejections`.
   - The ingestion service gains `rag.ingestion.chunks` and a per-run `rag.ingestion.run.duration`.

   JVM, Hikari and process meters are bound by Boot (FR-OBS-010).
2. **Trace identity without a new dependency (W3C Trace Context).**
   - A `TraceContextFilter` accepts or creates a W3C `traceparent` (version 00) and makes the trace id available through `RagTraceContext`. The id is also put in the MDC as `traceId`, next to `correlationId`.
   - The trace id is returned in the `traceparent` and `X-Trace-Id` response headers and in the body.
   - The Angular client sends a `traceparent` it generates per request (UI). The service uses it for its DB spans and attaches it as SQL comments (`/* traceparent=… */`, sanitised) to retrieval statements. It also uses it for provider-gateway spans.

   So one trace id spans UI → API → DB → provider (AC-M3.1-03) and is verifiable in tests without a tracing backend. A malformed incoming `traceparent` is replaced, never echoed.
3. **In-app execution trace store (WF-025, FR-CHAT-009, FR-OBS-013, FR-CHAT-003).**
   - `rag_trace` holds one row per request: trace id, correlation id, principal hash, strategy config id, model config id, prompt version id, status, timings, usage, cost, price-table version and sampled flag.
   - `rag_trace_step` holds one row per stage: embed, candidates, rerank, threshold/top-K, adjacency, context budget, generation and post-check. It stores timings, counts, and the candidate list with scores and the budget decisions (kept and dropped with the reason) as JSON.
   - Writes happen after the response is computed, outside the retrieval snapshot transaction, through a bounded asynchronous writer. On overflow the trace is dropped and counted, and the request never blocks. They run on the query service's role with INSERT only. The writer stores through a `TraceStore` (production: `JdbcTraceStore`); database-free test contexts substitute an in-memory store, so they never open a connection.
4. **Redaction and retention (NFR-PRV-003, SEC-003).** `rag.trace.capture`:
   - `NONE`: ids and timings only.
   - `REDACTED`: the **default**. Query and answer replaced by length and SHA-256, chunk contents by chunk ids.
   - `FULL`: refused unless the `dev` profile and a loopback listener are active, the same boundary as the DebugController.

   Retention is `rag.trace.retention` (default 7 days), purged by a scheduled delete through a dedicated SECURITY DEFINER function owned by the schema owner, so the runtime role still has no DELETE. Sampling is `rag.trace.sample-rate` (default 1.0; FR-CHAT-009 requires 100% when set to 1.0).
5. **OpenTelemetry export (HD-14, blocked on exact targets).** When approved:
   - `micrometer-tracing-bridge-otel` plus `opentelemetry-exporter-otlp`, at the versions managed by Spring Boot 4.1.3;
   - a pinned `jaegertracing` all-in-one image in a Compose profile `observability`;
   - Prometheus and Grafana images, also pinned, for WF-026 dashboards.

   The trace id produced in item 2 is W3C-compatible, so the exporter can adopt it without changing the API or the trace store. Until then WF-026 is served from Prometheus text plus an in-app summary endpoint.
6. **Health (FR-OBS-014, AC-M3.1-05).**
   - Readiness includes `db`. The Hikari `connectionTimeout` and `validationTimeout` and a statement timeout on the health query are set so that a database outage turns readiness DOWN within 10 s.
   - A disposable-database test stops the database and measures the transition.

## Consequences

- No new dependency is needed for AC-M3.1-02/03/05 or for WF-025.
- Exporting to an external backend waits for DR-G2-HD14 and does not block the in-app explorer.
