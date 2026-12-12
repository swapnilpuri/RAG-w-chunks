# ADR-0003: Module structure and the `rag-core` shared library

- **Status:** Proposed for detailed architecture approval at G2 (AC-M2-01). It follows the owner-approved consolidated architecture direction (ARCH-CONS, DECISION_REGISTER §E.1). It does not reopen that direction.
- **Date:** 2026-12-12
- **Findings / requirements:** ARCH-003, DOC-002, NFR-EXT-001, NFR-MNT-002. Decisions HD-04 and ARCH-CONS.

## Context

The approved target architecture is a **modular monolith first**. It keeps the two Spring Boot applications and extracts a shared `rag-core` library for schema ownership, the embedding provider abstraction and the chunk model.

HD-04 has already placed schema ownership in the `database-migrations` module, together with the schema contract (`SchemaContract`, `EmbeddingVectors`) that both services check at startup.

M3.1 introduces the first domain types that the two services must agree on byte for byte:

- **Source-span offsets.** Ingestion records them and the query service resolves citations against them (FR-CHK-014, FR-CHAT-002).
- **Embedding-profile identities.** Ingestion stamps them and retrieval filters on them (FR-EMB-004).
- **Knowledge-base scope identifiers** (M3.2).

If each service copies these rules, a citation can resolve in one service and not in the other. That is the kind of duplication ARCH-003 records for the embedding stacks.

## Decision

1. **Reactor modules:**
   - `database-migrations` stays the only schema owner (HD-04).
   - A new module **`rag-core`** is a plain Java 21 library with **no Spring and no JDBC**. Its only runtime dependencies are artifacts both services already use at approved versions: OkHttp 4.12.0 (HD-08b), and Jackson and SLF4J (managed by Spring Boot 4.1.3). It holds:
     - `GeminiEmbeddingClient`: the **single** HTTP embedding implementation (ARCH-003; see item 3);
     - `SourceSpan` and its validation, the citation side of the offset invariant;
     - `ContentAddressedId` and `CanonicalJson`, the content-hash identities of versioned configurations (ADR-0005);
     - `KnowledgeBaseId`, together with the default knowledge-base constant (ADR-0007).
   - The text normalisation stays in ingestion's `CanonicalText` (Batch 2B, ADR-0002), because ingestion is its only producer. Chunks are exact `[start, end)` slices of that canonical text, so the offset invariant is `canonical[start:end] == chunk.content`. The query service never re-normalises.
   - `demorag` and `document-streaming-ingestion-service` depend on `rag-core`. **They never depend on each other.**
2. **No new deployable service** is introduced in G2. The evaluation worker stays Java inside `demorag` (HD-09, ADR-0008). The tracing and identity backends are external containers (ADR-0006, ADR-0007).
3. **One embedding implementation (ARCH-003, allocated to M2).**
   - The two services contained byte-identical copies of a Gemini `EmbeddingService` and `EmbeddingConfig`; they differed in one log line.
   - The HTTP implementation moves to `rag-core` as `GeminiEmbeddingClient`.
   - Each service keeps its `EmbeddingService` and `EmbeddingConfig` class, with the same package and public API, as a thin Spring adapter that delegates to it. Accepted tests that mock or construct those classes therefore stay unchanged.
   - An architecture test in each service fails if any service source file uses OkHttp or contains the Gemini request code (ARCH-003 acceptance: "one embedding implementation used by ingestion and query paths (architecture test)").
   - The Spring AI `EmbeddingModel` bean that only the dev DebugController uses is unchanged (REV-A-02 runtime exclusion).
   - The provider-neutral embedding *profile* abstraction (FR-EMB-004 identity in M3.1; switching profiles in M7) builds on this single client.
4. **Extension points (NFR-EXT-001).** A new retrieval strategy, provider adapter or metric is added by implementing an interface and registering a configuration, without editing the orchestration code:
   - `RetrievalStrategy` (ADR-0005);
   - `ProviderGateway` (existing);
   - `BaselineMetric` (ADR-0008).

   An architecture test in `demorag` registers a sample strategy from test code only and proves that it runs through the same API and runner.

## Consequences

- The reactor gains one small module. It is built after `database-migrations` and before the services.
- **Rule:** `rag-core` must not acquire runtime dependencies beyond OkHttp, Jackson and SLF4J. In particular it takes no Spring and no JDBC. The Enforcer `rag-dependency-targets` rule (HD-08b) applies to it like every module.
- Duplicated normalisation code is a review defect: the engineering standards (§3) forbid re-implementing a `rag-core` rule in a service.

## Alternatives considered

| Option | Why not |
|---|---|
| Put shared types into `database-migrations` | Mixes schema-migration tooling (Flyway, CLI) with domain rules. Services already depend on it only for the contract and conformance checks. |
| Copy the types into each service | Two definitions of the offset invariant: exactly the ARCH-003 failure mode. |
| Extract a separate "core service" | A network hop for pure functions. Contradicts the modular-monolith direction. |
