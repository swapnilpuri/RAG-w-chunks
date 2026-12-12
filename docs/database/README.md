# Database: setup, module structure, migrations and roles

This guide covers M1.1-B (ARCH-001, HD-04, DEF-002 schema part) and M1.1-C (HD-01, DEF-004). The schema has exactly one owner, the `database-migrations` module. The services never create, migrate or repair the schema. They only check, at startup, that it conforms.

Related documents:
- [RECOVERY_RUNBOOK.md](RECOVERY_RUNBOOK.md): failed migrations, interrupted index builds, checksum mismatches, index rollback, and adoption of an existing database.
- [ADR-0001](../architecture/decisions/ADR-0001-central-migrations-and-two-stage-retrieval.md): why the design looks like this.

> **The legacy volume `document-streaming-ingestion-service_postgres_data` is protected.** Nothing in this repository refers to it, mounts it, migrates it or deletes it. Do not point `RAG_DB_URL` at the old ingestion database. Assessing it is AC-M1.1-07 and needs separate owner approval.

## 1. Quick start (development database)

Prerequisites:
- Docker with Compose v2.
- JDK 21. The build enforces `[21,22)`.
- A Bash shell. Linux, macOS and WSL have one. On Windows, use **Git Bash** to run the `scripts/db/*.sh` scripts; PowerShell equivalents are given below.

**Linux, macOS, WSL and Git Bash**

```bash
cp .env.example .env                 # then set the four passwords to distinct, non-empty values
bash scripts/db/up.sh                # preflight, then compose up, then wait until healthy (never migrates)
./mvnw -pl database-migrations -am package -DskipTests      # builds the command line once
bash scripts/db/rag-db.sh migrate    # explicit migration step (adds --expected-database rag_studio)
bash scripts/db/rag-db.sh validate   # Flyway validation plus full catalog conformance
```

**Windows PowerShell**

Run the scripts through Git Bash, so that the same preflight protects you:

```powershell
Copy-Item .env.example .env          # then edit the four passwords
& "C:\Program Files\Git\bin\bash.exe" scripts/db/up.sh
.\mvnw.cmd -pl database-migrations -am package -DskipTests
& "C:\Program Files\Git\bin\bash.exe" scripts/db/rag-db.sh migrate
& "C:\Program Files\Git\bin\bash.exe" scripts/db/rag-db.sh validate
```

You can also run the command line directly. It does not use `.env`, so set every value explicitly:

```powershell
$env:RAG_DB_URL = "jdbc:postgresql://127.0.0.1:55432/rag_studio"
$env:RAG_DB_USER = "rag_migrator"
$env:RAG_DB_PASSWORD = "<the RAG_MIGRATOR_PASSWORD value>"
java -jar (Get-ChildItem database-migrations\target\database-migrations-*-cli.jar).FullName migrate --expected-database rag_studio
```

**What the root `compose.yaml` guarantees**

| Property | How |
|---|---|
| Pinned image | `pgvector/pgvector:1.0.0-pg17@sha256:5b07d56d…0739061` (PostgreSQL 17, pgvector 1.0.0). No `latest` tag. |
| Own project and volume | Compose project `advancedragstudio`; volume `advancedragstudio_rag_studio_pgdata_v1`, labelled `com.rag.advancedragstudio.resource`. It is never an external or existing volume. |
| Required credentials | `RAG_DB_ADMIN_PASSWORD`, `RAG_MIGRATOR_PASSWORD`, `RAG_INGEST_PASSWORD` and `RAG_READER_PASSWORD` use `${VAR:?}`. Compose refuses to start if any is missing or empty. |
| Localhost only | `127.0.0.1:${RAG_DB_PORT:-55432}:5432`. Port 55432 avoids other local servers on 5432. |
| Deterministic readiness | The healthcheck runs a TCP `psql` query and requires the bootstrap marker `advancedragstudio:managed-database:v1` (the init phase listens on the socket only). `up.sh` uses `--wait`, so there are no sleeps. |
| Explicit migration | Containers never migrate. Run `rag-db.sh migrate` yourself. |
| Collisions fail closed | `scripts/db/preflight.sh` resolves the effective names with `docker compose config`. It refuses the protected legacy names, any container or volume of the same name that this project does not own, and a busy port. It never stops, renames or reuses anything. |

Stop the database with `docker compose -f compose.yaml stop`. **Do not** use `down -v` unless you mean to delete *this project's* development data.

**Retired definitions.** The ingestion module's `docker-compose.yaml` and `init.sql`, and `demorag/compose.yaml`, were removed in M1.1-B. They are kept as test fixtures only, under `database-migrations/src/test/resources/legacy-fixtures/`: `V0a_init_7bba3a1.sql`, `V0b_init_43d1e36.sql` (byte-identical to the last `init.sql`) and `retired-ingestion-docker-compose.yaml.retired`.

## 2. Connecting the services

Both services read their database identity only from external configuration. There is no fallback to the legacy database.

| Setting | Ingestion service | demorag (retrieval) |
|---|---|---|
| `RAG_DB_URL` | default `jdbc:postgresql://127.0.0.1:55432/rag_studio` | same |
| `DB_USERNAME` | default `rag_ingest` | default `rag_reader` |
| `DB_PASSWORD` | **required** (`RAG_INGEST_PASSWORD`) | **required** (`RAG_READER_PASSWORD`) |

At startup each service runs `RuntimeSchemaVerifier` through `DatabaseSchemaReadiness`. Startup fails, with a classified report and without changing anything, in these cases:
- the Flyway history is missing, failed or not current;
- the catalog does not conform: tables, columns, `vector(3072)`, constraints, indexes, ownership, the identity marker or PUBLIC privileges. One exception: a missing or invalid **ANN index** does not stop startup. The service starts degraded, and retrieval uses the exact path (see the [recovery runbook §4](RECOVERY_RUNBOOK.md#4-manual-rollback-of-the-ann-index-non-destructive));
- the runtime role is over-privileged (for example, connecting as `rag_migrator`) or lacks a privilege it needs.

The services set `spring.flyway.enabled=false`, `spring.sql.init.mode=never`, `spring.jpa.hibernate.ddl-auto=none` and `spring.jpa.generate-ddl=false`, and Spring AI's vector-store schema initialisation is off. The Maven Enforcer rule `ban-flyway-in-services` also keeps Flyway off their compile and runtime classpath; test scope is allowed.

## 3. Module structure

```
database-migrations/
  bootstrap/10-rag-bootstrap.sh            compose init hook: runs bootstrap.sql and sets login passwords
  src/main/resources/db/
    rag-bootstrap/bootstrap.sql            roles, pgvector extension, ownership, PUBLIC revokes, identity marker
    rag-migrations/                        the ONLY Flyway location
      V1__baseline_document_schema.sql     document_master, document_chunks (vector(3072)), as legacy init.sql
      V1_1__secondary_indexes.sql          the two relational indexes (idempotent only for identical, valid definitions)
      V1_2__runtime_grants_and_status_view.sql   rag_ingest DML, rag_reader SELECT, rag_schema_migration_status view
      V2__halfvec_hnsw_cosine_index.sql    CREATE INDEX CONCURRENTLY … hnsw ((embedding::halfvec(3072)) halfvec_cosine_ops)
      V2__halfvec_hnsw_cosine_index.sql.conf   executeInTransaction=false
      V3__ingestion_identity_and_jobs.sql  content_hash + PENDING/READY status, ingestion_job, UNIQUE(filename) dropped (HD-05, ADR-0002)
      V4__registry_provenance_traces_usage.sql   rag_config_version, chunk provenance and spans, rag_trace(_step), rag_usage_ledger, rag_purge_traces (ADR-0005/0006/0009)
      V5__knowledge_base_scope_and_access.sql    knowledge_base, kb_id on documents and chunks, kb_grant, document_acl, rag_principal_role, audit_event (ADR-0007)
    rag-manual/                            operator-only SQL, never run automatically
      rollback-ann-index.sql, recreate-ann-index.sql, rollback-v3.sql (RECOVERY_RUNBOOK §6),
      rollback-v5.sql, rollback-v4.sql (RECOVERY_RUNBOOK §6.1; V5 first)
  src/main/java/com/rag/learning/db/
    cli/        RagDbCli (info, validate, conformance, checksum, verify-restore, migrate, adopt, recover-v2),
                RagFlyway (fixed configuration), TargetGuard (refuses unsafe targets)
    conformance/ SchemaConformanceChecker (structure / adoption / full), RuntimeSchemaVerifier (services)
    contract/   SchemaContract (names, 3072, index definition), EmbeddingVectors + EmbeddingValidationException
    verify/     BackupManifest, LogicalChecksum (row counts and content checksums)
  src/test/…    unit tests; *IT run only in the disposable database lane (profile db-it)
```

The module produces a plain jar, which the services depend on for the contract, conformance and validation classes, and an executable `*-cli.jar`.

**Fixed Flyway configuration (`RagFlyway`):** Flyway 11.7.2, pinned by the Spring Boot BOM.
- One location: `classpath:db/rag-migrations`.
- `cleanDisabled=true`; `baselineOnMigrate=false`. A baseline happens only inside `adopt`, after its checks.
- `validateOnMigrate=true`; out-of-order and missing migrations are not ignored.
- `initSql = SET ROLE rag_schema_owner`, so migrations run as the schema owner while the migrator login holds no table privileges itself.
- `postgresql.transactional.lock=false`. Flyway's default transactional advisory lock would block `CREATE INDEX CONCURRENTLY` indefinitely; `MigrationRecoveryIT` proves this.

Nothing migrates during a Maven build: no Flyway Maven plugin, and no migration in any test outside the disposable lane.

## 4. Roles

| Role | Login | Purpose and privileges |
|---|---|---|
| `rag_schema_owner` | no | Owns the database, schema `public`, every table, index and view. Only reachable via `SET ROLE` by the migrator. |
| `rag_migrator` | yes | Runs Flyway. Member of `rag_schema_owner` **`INHERIT FALSE, SET TRUE`**, so it cannot change the schema without explicitly assuming the owner role. No table privileges of its own. |
| `rag_ingest` | yes | Ingestion service: `SELECT, INSERT, UPDATE, DELETE` on the two application tables. No DDL, `TRUNCATE`, `REFERENCES`, `TRIGGER`, history access, or `CREATE`/`TEMPORARY` on the database. |
| `rag_reader` | yes | Retrieval service: `SELECT` on the two application tables and the status view. Nothing else. |

`PUBLIC` has no `CONNECT`, `TEMPORARY` or schema `CREATE`/`USAGE`. Role membership needs PostgreSQL 16+ syntax; the bootstrap refuses servers older than 17.

Negative permission tests are in `RuntimeRolePrivilegeIT` (5 tests). The service startup refusals for wrong roles are in `IngestionDatabaseIT` and `DemoragDatabaseIT`.

## 5. Migration runbook (normal operation)

1. **Before:** run `rag-db.sh info` and `rag-db.sh validate`. Validation must pass, or report only pending migrations.
2. **Migrate:** run `rag-db.sh migrate`. `--expected-database` is mandatory and is checked against `current_database()`. `TargetGuard` refuses:
   - a server older than 17;
   - a database without the identity marker;
   - the legacy database names;
   - a database that is not managed.
3. **V2 duration:** V2 builds the HNSW index with `CREATE INDEX CONCURRENTLY`. Writes continue during the build. The duration grows with the number of chunks. If it is interrupted, follow [RECOVERY_RUNBOOK.md §2](RECOVERY_RUNBOOK.md#2-v2-index-build-interrupted-or-failed).
4. **After:** run `rag-db.sh validate`, then restart or start the services. They verify the schema themselves.
5. **Never:**
   - `flyway clean`, `repair` without `recover-v2`, or `baselineOnMigrate`;
   - editing an applied migration (the checksum mismatch is detected everywhere and never repaired automatically);
   - running migrations from a service.

Adding a migration means adding a new `V<n>__*.sql` file. Applied files are immutable. `SchemaContract` and `SchemaConformanceChecker` must be updated in the same change, or the services will refuse to start.

## 6. Embeddings and retrieval (M1.1-C)

**Dimension.** `SchemaContract.EMBEDDING_DIMENSIONS = 3072` is the single authority. `embedding.dimension` is no longer configurable. Both `EmbeddingConfig` classes and demorag's `spring.ai.vectorstore.pgvector.dimensions` are checked against it at startup. The schema verifier checks the `vector(3072)` column. None of these checks calls a provider.

**Validation.** `EmbeddingVectors.validate` runs before any query SQL and before persistence. It rejects an embedding with a classified `EmbeddingValidationException`:
- `EMBEDDING_MISSING`;
- `EMBEDDING_DIMENSION_MISMATCH`;
- `EMBEDDING_NON_FINITE_VALUE`;
- `EMBEDDING_ZERO_NORM`;
- `EMBEDDING_HALFVEC_OVERFLOW` (outside ±65504).

Vectors are never truncated, padded or re-embedded. A rejected chunk rolls the whole document back.

**Two-stage retrieval** (`ChunkRetrievalService`, cosine throughout):

0. **One snapshot.** Each retrieval is one read-only REPEATABLE READ `REQUIRES_NEW` transaction. It starts with `LOCK TABLE … IN ACCESS SHARE MODE`, which pins the index against a non-concurrent drop or replace. The index check, candidates, usable-row count, rerank and any exact fallback then all read the same snapshot, so concurrent ingestion or deletion cannot change a result half-way (REV-B1-04).
1. **ANN candidates.** `ORDER BY (dc.embedding::halfvec(3072)) <=> ?::halfvec(3072) LIMIT ?`, with bound parameters, after `set_config(…, true)` of `hnsw.ef_search`, `plan_cache_mode=force_custom_plan` and `hnsw.iterative_scan=strict_order` (the pgvector 1.0.0 default, pinned). The settings and the isolation level never leak to pooled connections.
2. **Exact rerank.** The candidates are re-scored with `embedding <=> ?::vector` on the full-precision column. Rows with an undefined distance (zero vectors) are dropped. The order is `distance, id COLLATE "C"`, which makes it deterministic.

The callers apply the similarity threshold (`similarity = 1 − cosine distance`) and top-K after the rerank. Basic RAG takes top-K and then applies the threshold; Enhanced RAG applies the threshold, then takes top-K and adds adjacent chunks. These are the pre-existing semantics.

| Property (demorag) | Default | Rule (validated at startup) |
|---|---|---|
| `rag.retrieval.mode` | `ANN` | `ANN` or `EXACT` (reference path, no index) |
| `rag.retrieval.top-k` | 5 | > 0 |
| `rag.retrieval.candidates` | 40 | > 0 and ≥ top-k |
| `rag.retrieval.ef-search` | 100 | > 0, ≥ candidates, ≤ 1000 |
| `rag.retrieval.similarity-threshold` | 0.3 | finite, in [-1, 1] |
| `rag.retrieval.fallback-to-exact` | true | exact path in the same snapshot with a reason, or `RetrievalUnavailableException` when false: `ANN_INDEX_UNAVAILABLE` (missing, not valid or not ready), `ANN_INDEX_DEFINITION_MISMATCH` (the definition, owning table or a rival hnsw/ivfflat index differs from V2; never trusted by name and flags), `ANN_CANDIDATE_UNDERFILL` (stage 1 returned fewer ids than the snapshot's usable rows, capped at `candidates`). `ANN_CANDIDATES_NOT_READY` (Batch 2B: after the rerank, fewer candidates belong to `READY` documents than the snapshot can supply, for example while a document is staged `PENDING`). Only chunks of `READY` documents are ever returned. A corpus smaller than `candidates` is not a fallback (`corpusSmallerThanCandidates`). Database errors always propagate. |

Database errors propagate as errors. They are never reported as "no relevant information".

`spring.ai.vectorstore.pgvector.distance-type` is `COSINE_DISTANCE`. The earlier `NEGATIVE_INNER_PRODUCT` did not match the cosine index. The Spring AI `PgVectorStore` is not used for retrieval; only the dev-only debug controller touches it.

**Benchmark.** `RetrievalBenchmarkIT` uses generated vectors and writes `demorag/target/it-reports/retrieval-benchmark.md`. Its results and the halfvec limitations are in the [Batch 1 review](../milestones/M1.1/M1.1-BATCH1_CONSOLIDATED_REVIEW.md#6-retrieval-benchmark-ac-fr-emb-010). Plans depend on corpus size: re-check `EXPLAIN` on a real corpus before changing `candidates`.

## 7. Tests that touch a database

They run only in the **disposable database lane**, `scripts/ci/run-db-integration-tests.sh` (Maven profile `db-it`). The lane works as follows:
- It creates an `--internal` Docker network with two fixture servers, pinned by digest: PostgreSQL 17 / pgvector 1.0.0, and the legacy PostgreSQL 15 / pgvector 0.5.1 used for the V0a/V0b fixtures.
- It runs Maven **offline** in a runner container with no Docker socket, no host network and no secrets.
- Credentials are random for each run. It removes only the resources labelled with that run's id.
- It fails when a participating module runs zero integration tests or skips any.
- CI runs it inside the mandatory job "Build and test (JDK 21, root reactor)". The evidence step then requires each named suite and attributes the egress probes: 8/8 direct-IP and 2/2 DNS probes blocked (REV-A-05).

Local run (Git Bash or Linux):

```bash
bash scripts/ci/run-db-integration-tests.sh                          # everything
RAG_IT_ALLOW_EMPTY_MODULES=1 bash scripts/ci/run-db-integration-tests.sh \
    -pl demorag -am -Dit.test=RetrievalCorrectnessIT -Dfailsafe.failIfNoSpecifiedTests=false   # one suite (local only)
```

On Docker Desktop for Windows, set `RAG_IT_RUNNER_USER=0:0` if earlier container builds left `target/` owned by root. Ordinary unit tests (`./mvnw clean verify`) need no database and no Docker.
