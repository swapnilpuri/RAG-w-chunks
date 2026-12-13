# ADR-0005: Strategy registry and versioned configurations

- **Status:** Proposed for detailed architecture approval at G2 (AC-M2-01). It implements target-architecture §5.1 (approved direction).
- **Date:** 2026-12-12
- **Requirements:** FR-RET-003, FR-RET-020, FR-CHAT-001, FR-CHAT-008, FR-EMB-004, FR-MDL-008, FR-MDL-009, FR-MDL-010, FR-MDL-011, NFR-EXT-001, NFR-REPRO-001 (prepared for M4.1).

## Decision

1. **Configurations are immutable and content-addressed.**
   - Strategy configurations, embedding profiles, model configurations and prompt versions are each stored as one row.
   - Each row has a **canonical JSON body** (sorted keys, no insignificant whitespace, numbers in their shortest round-trip form).
   - The id is `<kind>:<name>:<sha256(canonical body) first 16 hex>`, for example `strategy:baseline-dense:3f9a…`.
   - Changing any parameter gives a new id, so a new version exists by construction (FR-MDL-010, FR-EMB-004). Rows are never updated.
   - The database rejects UPDATE and DELETE for the runtime roles: they are granted SELECT and INSERT only.
2. **One table** (migration V4, owned by `database-migrations`): `rag_config_version`.
   - Columns: `id`, `kind` (`EMBEDDING`, `MODEL`, `PROMPT`, `STRATEGY`, `PRICE`), `name`, `body` (the canonical JSON text), `body_sha256` and `created_at`.
   - The database checks the identity itself:
     - `body_sha256` must equal `sha256(body)`;
     - `id` must equal `lower(kind):name:left(body_sha256, 16)`.

     So a stored body can never disagree with its id.
   - **History and diff (FR-MDL-011):** the versions of one name, ordered by `created_at`. A diff compares the canonical bodies of two versions.
   - **References** (strategy to embedding profile, model and prompt) are ids inside the strategy body, and every one is checked to exist when the strategy is registered.
   - A single table instead of one table per kind gives the same guarantees with less schema surface. The typed fields (provider, model, dimensions, template) live in the body.

3. **Registration.**
   - At startup the query service computes the ids of its *effective* configuration: properties, the prompt template file and the provider model settings.
   - It registers them idempotently (`INSERT … ON CONFLICT DO NOTHING`), in declaration order (a strategy's embedding profile first), off the request path: `ConfigurationRegistrar` runs before the first execution trace is written and is retried before later traces while the database is unavailable, so a trace never names an unregistered version and a registration failure never fails a request.
   - Ingestion registers its embedding profile the same way.
   - *As implemented (M3.1):* strategies are versioned over `{type, parameters, embeddingProfile}`. The strategy body does not yet reference model or prompt versions: the model version is registered by the usage ledger (ADR-0009) and prompt versions follow with the prompt registry (M4.1).

   Therefore every execution references ids that exist in the registry (FR-MDL-008/009, FR-CHAT-008).
4. **Built-in strategies.** The existing pipelines become the first two registered strategies, without changing their behaviour:

   | Strategy name | Today | Type |
   |---|---|---|
   | `baseline-dense` | Basic (`/ask`) | `DENSE` |
   | `baseline-adjacent` | Enhanced (`/ask-enhanced`) | `DENSE_ADJACENT` |

   Their parameters (top-K, threshold, adjacency window, candidates, `ef_search`, mode) are the effective `rag.retrieval.*` values. The original target-architecture names `baseline-dense-v1` and `baseline-adjacent-v1` become *versions* of those names, so the version suffix is not part of the name.
5. **One execution path.**
   - `StrategyRegistry` resolves a strategy name, or a full id, to a `RetrievalStrategy` implementation (the SPI) plus its configuration.
   - `/api/rag/v1/ask*`, the new `strategy` request field, the streaming endpoint, the retrieval playground and the baseline runner all call `StrategyExecutor.execute(strategyId, query, scope)`.
   - The same config id therefore runs through the API and through the runner (FR-RET-020).
6. **Chunk provenance.**
   - `document_chunks` gains `embedding_profile_key` (FR-EMB-004, with a foreign key to the registry), `source_start` and `source_end` (FR-CHK-014).
   - The key is the registry row's `content_key`: the same 64-bit hash prefix as the id, stored as a `BIGINT` and checked against the body, so it is as content-addressed and database-independent as the id. It costs 8 bytes per chunk instead of about 47 for the text id.
   - Why not the text id: the wider heap changed the stage-1 plan. pgvector's HNSW cost estimate compares the index pages it expects to read with the table's heap pages. On the benchmark corpus, the text id grew the heap from 163 to 243 pages and the `(candidates 10, ef_search 10)` setting lost its index scan; with the key the heap is about 192 pages and all three index settings keep it (`RetrievalBenchmarkIT`). APIs and traces still show the text id, resolved through the unique key.
   - Pre-existing rows keep NULL offsets. Pre-existing embeddings are labelled with the registered profile `legacy-unversioned` (model and task type unrecorded).
   - This is a provenance label, not a content backfill: no chunk text or vector changes, so ADR-0002's "no backfill" rule for content hashes is unaffected.
   - A reprocess (M6.1) fills the offsets. Citations of such rows carry `spanStatus = UNAVAILABLE` and are counted separately. They are never presented as resolved.
7. **Retrieval-only mode.** A strategy can run with `generation = false`, in which case the pipeline stops after the context builder. This is how the playground (WF-012) and the baseline runner (ADR-0008) run with zero model calls.

## Consequences

- **`strategyId` in the v1 response keeps its existing values** (`basic-v1`, `enhanced-v1`) for compatibility (HD-06). Each built-in strategy records this as its `legacyId`. Two additive fields carry the registry identity:
  - `strategy`: the registry name;
  - `strategyConfigId`: the full versioned id.
- A configuration change no longer silently changes a "strategy". Results are always attributable to an exact version.
- Extension (NFR-EXT-001): a new `RetrievalStrategy` bean plus a configuration registers a new strategy. The executor and the controllers are not modified, and the architecture test proves it.
  - *As implemented (M3.1):* `RetrievalStrategy` declares `name`, `legacyId`, `service`, `type`, `parameters` and `answer(RagQuery)`. The built-ins delegate to the existing Basic and Enhanced services, so their behaviour and the v1 values are unchanged. `StrategyRegistry` fails the start on a duplicate name or v1 id. POST `/ask` accepts `strategy` (a name or a version id, not combined with `enhanced: true`); an unknown strategy is a 400 `INVALID_REQUEST` before any provider call. `StrategyExtensionArchitectureTest` registers a sample strategy from test code only and shows that it runs through the v1 API by name and by version id and is traced with its version. It also checks that the executor, the registry and the controller name no concrete strategy.

## Alternatives considered

| Option | Why not |
|---|---|
| Mutable rows with a version column | Updates can rewrite history; immutability makes reproducibility (NFR-REPRO-001) a database property. |
| Configurations only in application properties | Runs could not be referenced after a property change. |
