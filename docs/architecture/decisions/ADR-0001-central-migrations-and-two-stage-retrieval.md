# ADR-0001: Central database migrations and two-stage cosine retrieval

- **Status:** Implemented in M1.1 Batch 1 (M1.1-B, M1.1-C, synthetic M1.1-D). The owner's approval of the underlying decisions HD-01 and HD-04 is recorded in M0. This ADR records how they were implemented. **Not yet independently reviewed or accepted.**
- **Date:** 2026-12-09
- **Findings / decisions:** ARCH-001, DEF-002, DEF-004, HD-01, HD-04, ND-3; FR-EMB-010.

## Context

Before M1.1 the system had several problems:
- **Two schema owners.** The ingestion service's `init.sql` ran on the first container start, and both services could create objects: JPA `ddl-auto`, and Spring AI `initialize-schema`.
- **No index.** The schema stored `vector(3072)`, but its HNSW index on that column cannot exist, because pgvector indexes at most 2000 `vector` dimensions. Every query was therefore a full scan.
- **Wrong metric.** Retrieval used `<#>` (negative inner product), while the embedding model's vectors are compared by cosine.
- **Unchecked dimension.** The embedding dimension was a free property, unchecked against the database.

A 768-dimension legacy volume exists on developer machines and must be preserved (ND-3).

## Decision

1. **One schema owner.** A `database-migrations` module owns the schema with Flyway, pinned by the Boot BOM to 11.7.2. Its fixed configuration: one location, `cleanDisabled`, no `baselineOnMigrate`, `validateOnMigrate`, `SET ROLE rag_schema_owner` initSql, and the transactional lock disabled for `CREATE INDEX CONCURRENTLY`. Migrations run only through its command line, as an explicit operator step. They never run during a build, at service startup or at container start.
2. **Four roles with least privilege:**
   - `rag_schema_owner` (no login, owns everything);
   - `rag_migrator` (`INHERIT FALSE, SET TRUE` into the owner role, no table privileges of its own);
   - `rag_ingest` (DML on two tables);
   - `rag_reader` (SELECT).

   A superuser bootstrap creates the roles, the extension and an identity marker, and revokes PUBLIC privileges.
3. **Services validate the schema, never change it.** `RuntimeSchemaVerifier` checks the history, catalog conformance and the role's own privileges at startup, and fails closed. A missing ANN index alone is a degraded mode, not a failure. Flyway is banned from service runtime classpaths by an Enforcer rule.
4. **Schema:**
   - **V1:** the `init.sql` tables, with `vector(3072)` kept at full precision.
   - **V1.1:** the secondary indexes.
   - **V1.2:** grants and a status view.
   - **V2:** `CREATE INDEX CONCURRENTLY … USING hnsw ((embedding::halfvec(3072)) halfvec_cosine_ops) WITH (m=16, ef_construction=64)`, non-transactional.

   It requires PostgreSQL 17 and pgvector 1.0.0 (`pgvector/pgvector:1.0.0-pg17`, pinned by digest).
5. **Explicit adoption.** An existing database is adopted only through `adopt`. It runs after a structure check, a restore-verified backup (pg_dump → pg_restore → logical checksum comparison → manifest with SHA-256) and a bootstrap. It baselines at V1 and re-verifies the data afterwards.
6. **Retrieval** has two stages, both cosine:
   - halfvec HNSW candidates, with a transaction-local `hnsw.ef_search` and bound parameters;
   - an exact full-precision rerank, with a deterministic tie-break.

   The threshold and top-K apply after the rerank. An exact mode is the reference.

   Consolidated-review corrections:
   - Both stages read one REPEATABLE READ snapshot (REV-B1-04).
   - The exact fallback carries a distinct reason for each case: an unavailable index, a drifted definition (REV-B1-05) or candidate underfill (REV-B1-03).
   - Adoption runs inside an enforced maintenance boundary (REV-B1-01).
   - Restore verification identifies databases physically (REV-B1-02).
7. **Dimension authority.** `SchemaContract.EMBEDDING_DIMENSIONS = 3072` is the only source. Embeddings are validated at the retrieval and persistence boundaries and rejected with a classified error. They are never adjusted.

## Alternatives considered

| Alternative | Why not |
|---|---|
| Liquibase, or Flyway inside each service | Two owners again; services would hold DDL privileges. |
| `baselineOnMigrate=true` | It silently adopts any database, including the wrong one. Adoption must be deliberate and backed up. |
| Reduce stored vectors to ≤ 2000 dims, or store `halfvec` | Changes stored data and loses precision for the rerank. Re-embedding is out of scope. |
| IVFFlat on halfvec | Needs training data and periodic rebuilds; HNSW was approved (HD-01). |
| Exact search only | Correct but linear in corpus size: about 51 ms for 10k chunks in the benchmark, against about 3 ms for the ANN default. |
| Testcontainers in the test JVM | Needs a Docker socket in the build. The lane gives the runner no socket, no secrets and no internet route; the fixtures run on an internal network. |
| Validate embeddings inside `EmbeddingService` | Would change the behaviour of accepted provider tests (a 3-dimension sentinel). Boundary validation keeps them unchanged. |

## Consequences

- An extra operator step: `rag-db.sh migrate`. Startup fails loudly when it was not run.
- PostgreSQL 17 is required. The legacy PostgreSQL 15 / pgvector 0.5.1 shapes cannot be adopted in place. Upgrading them is out of scope, and AC-M1.1-07 is a separate authorisation.
- **halfvec** ranks candidates at half precision; the measured distance deviation is about 2.6e-5. A true neighbour outside the candidate set is missed, and recall depends on `candidates` and `ef_search`. Stage 2 makes every returned score exact.
- At large candidate counts on a small corpus, the planner may choose a scan instead of the index; the benchmark shows this at 200/400. Re-check plans for real corpora.
- The HNSW parameters `m` and `ef_construction` are fixed in V2. Changing them needs a new migration. Only `ef_search` and `candidates` can be tuned at runtime.
- The Spring AI `PgVectorStore` is no longer used for retrieval. The dev-only debug controller still uses it, with the limitations recorded in the Batch 1 review.
