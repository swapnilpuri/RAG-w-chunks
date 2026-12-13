# Database recovery runbook (M1.1-D)

These procedures are for operators. Each step inspects state before it changes anything, and nothing here repairs blindly. Every procedure was exercised on **synthetic, disposable databases** in the database integration lane; the test that covers each one is named. None was run against the protected legacy volume `document-streaming-ingestion-service_postgres_data`, and none may be, without separate owner approval (AC-M1.1-07).

Conventions:
- `rag-db.sh` stands for `bash scripts/db/rag-db.sh` from the repository root. On Windows, use Git Bash; see [README §1](README.md#1-quick-start-development-database).
- Commands that change the database need `--expected-database`. `TargetGuard` refuses a database without the identity marker, the legacy name `rag_db`, or a server older than PostgreSQL 17.
- Exit codes: 0 ok, 1 error, 2 usage, 3 refused or not conforming (nothing changed), 4 validation failed.

## 0. First response for any failure

1. Stop. Do not run `flyway repair`, `clean`, `DROP` or any manual DDL.
2. Capture the state with `rag-db.sh info`, then `rag-db.sh validate`, then `rag-db.sh conformance --mode full`. Keep the output.
3. Choose the section below that matches the **reported** state. If none matches exactly, escalate: do not improvise.

## 1. A transactional migration (V1, V1.1 or V1.2) failed

- **State:** PostgreSQL rolls back the whole migration and its history row. `info` shows the version as pending, not failed. No partial objects remain.
- **Action:** fix the cause (for example, a pre-existing non-equivalent index on an adopted database; V1.1 refuses rather than replacing it). Then run `rag-db.sh migrate` again.
- **Evidence:** `MigrationRecoveryIT.transactionalMigrationFailureRollsBackAndARestartSucceeds`, `LegacyAdoptionIT.aV0bVariantWithANonEquivalentSecondaryIndexIsRefusedBeforeAnyChange`.

## 2. V2 index build interrupted or failed

V2 runs `CREATE INDEX CONCURRENTLY` outside a transaction. If the build is cancelled, or the session or server dies, two things remain:
- an **invalid** index (`indisvalid = false`);
- a **failed** V2 row in the history.

Services keep running in that state. Retrieval uses the exact path with reason `ANN_INDEX_UNAVAILABLE`, or refuses if `rag.retrieval.fallback-to-exact=false`.

1. **Inspect** the history and the index:
   ```bash
   rag-db.sh info
   ```
   ```sql
   SELECT indisvalid, indisready, pg_get_indexdef(indexrelid)
     FROM pg_index WHERE indexrelid = to_regclass('public.document_chunks_embedding_halfvec_cosine_idx');
   ```
2. **Recover** with the guarded command:
   ```bash
   rag-db.sh recover-v2 --confirm-drop-invalid-index document_chunks_embedding_halfvec_cosine_idx
   ```
   `recover-v2` proceeds only if:
   - Flyway reports exactly one problem, a failed V2;
   - the index is absent, or is invalid **and** has exactly the V2 definition.

   Then it drops that positively identified invalid index (`DROP INDEX CONCURRENTLY`) and removes the failed history row. It touches no table data. Otherwise it refuses with exit code 3 and changes nothing: if the index is valid, its definition differs, or another migration is also failing.
3. **Retry:** `rag-db.sh migrate`, then `rag-db.sh validate`.

**Evidence:** `MigrationRecoveryIT.interruptedConcurrentIndexBuildIsDetectedAndRecoveredWithoutDataLoss`. It cancels the build mid-way, checks detection, recovers, and finds row counts and content checksums unchanged. `MigrationRecoveryIT.flywayDefaultTransactionalLockBlocksV2WhileTheRagConfigurationCompletesIt` shows why the transactional lock is disabled.

## 3. Checksum mismatch (an applied migration file was changed)

- **State:** `validate` returns 4 and reports the version. The services refuse to start.
- **Action:** restore the original file from version control. Applied migrations are immutable; fix forward with a new version. Never use `repair` to accept a changed checksum.
- **Evidence:** `MigrationRecoveryIT.checksumMismatchIsDetectedEverywhereAndNeverRepairedAutomatically`.

## 4. Manual rollback of the ANN index (non-destructive)

Use this when the HNSW index itself is suspected, for example its build cost or a planner problem, and you want to run on the exact path. No document, chunk, metadata or stored vector changes.

1. **Inspect:** run the `pg_index` query from §2, then `rag-db.sh validate`, which should pass.
2. **Roll back:** run `database-migrations/src/main/resources/db/rag-manual/rollback-ann-index.sql` with `psql` as `rag_migrator`, in autocommit. It runs `SET ROLE rag_schema_owner`, then `DROP INDEX CONCURRENTLY IF EXISTS …`, then `RESET ROLE`.
3. **Effect:**
   - The history still records V2, so `validate` reports `INDEX_MISSING`.
   - The services keep running, and they can also start while the index is missing: the runtime verifier reports the ANN index as unavailable instead of failing.
   - Retrieval uses the exact path with `ANN_INDEX_UNAVAILABLE`, or refuses queries if `rag.retrieval.fallback-to-exact=false`.
4. **Restore:** run `rag-manual/recreate-ann-index.sql` the same way. It is identical to V2. Then confirm `indisvalid` and `indisready` are true and that `rag-db.sh validate` passes. If an *invalid* index of that name exists, do not use the script: follow §2.

**Evidence:**
- `MigrationRecoveryIT.manualIndexRollbackKeepsDataAndServicesDegradeUntilTheIndexIsRecreated`: data checksums unchanged, verifier degraded, recreated index valid.
- `RetrievalCorrectnessIT.aMissingAnnIndexFallsBackToTheExactPathWithAnExplicitReasonAndDatabaseFailuresPropagate`: service fallback and recreation.
- `RetrievalBenchmarkIT`: rebuilds the index with the script.

## 5. Explicit adoption of an existing database (synthetic legacy fixtures only)

The goal is to take over a database created by the retired `init.sql` without losing data. There is **no** `baselineOnMigrate`: adoption is a separate command with preconditions, and it is refused unless every one is met.

**Preconditions:**
- **PostgreSQL 17** with pgvector ≥ 0.7 (halfvec). The historical `ankane/pgvector:v0.5.1` (PostgreSQL 15) shapes are rejected, with no side effects:
  - the bootstrap refuses with "requires PostgreSQL 17 or newer";
  - catalog snapshots and checksums stay unchanged.

  Upgrading a server or a volume is out of scope.
- **The 3072-dimension schema.** **V0a** (`7bba3a1`: `vector(768)` with an IVFFlat index) is refused with classified issues: `EMBEDDING_DIMENSION_INCOMPATIBLE`, `UNEXPECTED_INDEX`, `SERVER_VERSION_UNSUPPORTED` and `EXTENSION_VERSION_UNSUPPORTED`. It can never be adopted by this procedure, because vectors are not re-embedded, truncated or padded.
- The V0b schema as deployed: the 3072-dimension `vector` HNSW statement of `init.sql` failed ("2000 dimensions"), so no ANN index exists.

**Steps:**
1. **Read-only structure check:** `rag-db.sh conformance --mode structure`, as an administrator, on the not-yet-bootstrapped copy. The schema must be V1-compatible.
2. **Back up and restore-test:**
   - Run `pg_dump -Fc` of the database.
   - Run `pg_restore` into a **separate, new** database.
   - Run `rag-db.sh verify-restore --restored-url … --backup-file … --manifest …`. It:
     - identifies both databases on the server, not by URL text: cluster `system_identifier`, database OID and a live same-cluster probe (a random `application_name` looked up in `pg_stat_activity`). A "restore" URL that reaches the source itself (another port form, parameters, host list or user) is **refused**;
     - requires a `pg_dump -Fc` archive whose header names the source database;
     - compares the schema fingerprint (columns, constraints, indexes; owners and ACLs excluded) as well as row counts and logical content checksums;
     - writes a manifest (format v2) with the OIDs, system identifiers, archive header, schema fingerprints and the backup's SHA-256. A FAILED verification blocks adoption.
3. **Bootstrap** (administrator). This creates the roles, the marker and ownership; table data is untouched. Then run `rag-db.sh conformance --mode adoption`.
4. **Adopt:**
   ```bash
   rag-db.sh adopt --backup-manifest FILE --backup-file FILE
   ```
   **Stop the services first.** Adoption runs inside a maintenance boundary and is refused otherwise:
   - an operation lock: a concurrent `migrate`, `adopt` or `recover-v2` on the database is refused;
   - maintenance mode: CONNECT is revoked from `rag_ingest` and `rag_reader` (restored afterwards, whatever the outcome), and adoption is refused while any other session is connected;
   - `EXCLUSIVE` locks on both tables, in one REPEATABLE READ transaction, from the checks until the baseline is recorded. Reads still work, but every write blocks, including an administrator's.

   Inside that transaction it refuses if the database has history, does not conform to V1, or the manifest is not a PASSED v2 manifest of **this physical database** (name, OID, system identifier). It also refuses if the backup's SHA-256 or archive database differs, or if the schema or data changed since the backup. Otherwise it baselines at **V1** and releases the table locks, because V1.1 and V2 need them. It then repeats the session check, runs V1.1, V1.2 and V2, checks the sessions again and re-compares the checksums. A session that appears after the baseline stops adoption before the migrations (`BOUNDARY VIOLATED`); changed data reports `DATA CHANGED`. Restore from the verified backup in either case.

   *Boundary limit:* a non-superuser tool cannot lock out a superuser. Between the baseline and the end of the migrations, an administrator session is detected and reported, not prevented; administrators must stay off the database.
5. **Verify:** `rag-db.sh validate`; start the services, which verify the schema themselves.

**Evidence:** `LegacyAdoptionIT` (6 tests):
- V0a (768 dimensions, IVFFlat, PG15) rejected with no side effects;
- V0b on PG15 rejected;
- V0b adopted, with vectors bit-identical and history `1/BASELINE, 1.1, 1.2, 2`;
- V0b without secondary indexes: V1.1 creates them;
- blocked cases: FAILED verification, SHA mismatch, data changed after the backup;
- a non-equivalent index refused.

`AdoptionBoundaryIT` (4) and `RestoreIdentityIT` (4) cover the boundary (sessions refused; runtime roles cannot connect and writes block during verification; concurrent operations refused; post-baseline intruder stops adoption) and the identity checks (same database through five URL/user forms refused; schema-only difference fails; foreign or non-archive backup refused; tampered manifest refused).

> Running this procedure on the real legacy volume is **not authorised**. AC-M1.1-07 needs a separate owner approval for a read-only assessment of a restored copy under a new name.

## 6. V3 (ingestion identity and job records)

V3 is additive and runs in one transaction. If it fails, nothing is applied: follow §0 and §1.

**What V3 adds** ([ADR-0002](../architecture/decisions/ADR-0002-content-identity-and-staged-ingestion.md)):
- on `document_master`: `content_hash`, which stays `NULL` for existing rows, and `status`, which is `READY` for existing rows;
- the unique partial index `document_master_content_hash_key`;
- the table `ingestion_job`.

It drops UNIQUE(filename). It does not change any existing document, chunk or vector, and there is no hash backfill.

**Manual rollback** (`database-migrations/src/main/resources/db/rag-manual/rollback-v3.sql`). Use it only if V3 itself must be removed.
1. **Preconditions:**
   - both services are stopped;
   - a verified backup exists;
   - `rag-db.sh info` shows V3 applied;
   - `ingestion_job` has been exported, if the audit trail is needed.
2. **Run:** `psql` as `rag_migrator`, with `SET ROLE rag_schema_owner`, then the script. It runs in one transaction.
3. **Refusals (nothing is changed):**
   - a document is not `READY`: start the ingestion service once so that recovery runs (§7), or let the running ingestion finish;
   - a filename occurs more than once: UNIQUE(filename) cannot be restored without deleting documents, which the script never does. Escalate;
   - V4 or V5 is still applied: roll them back first (§6.1), V5 before V4.
4. **Effect:**
   - Kept: documents and chunks.
   - Lost: job rows, hashes and status.
   - Restored: UNIQUE(filename).
   - Removed: the V3 history row.

   Full conformance then reports the missing V3 objects (`HISTORY_VERSION_MISSING`, `TABLE_MISSING`), so this version of the services does not start. Running `rag-db.sh migrate` applies V3 again, and the database conforms.

**Evidence:**
- `IngestionIdentitySchemaIT.theManualRollbackRestoresTheV2SchemaAndKeepsDocumentsAndChunks`;
- `…theManualRollbackRefusesDuplicateFilenamesOrPendingDocumentsAndChangesNothing`;
- `…v3PreservesExistingRowsIdentitiesAndVectorsAndAddsNoHashes`.

## 6.1 V4 and V5 (registry, provenance, traces, usage, knowledge-base scope)

V4 and V5 each run in one transaction. If either fails, nothing of that version is applied: follow §0 and §1.

**What V4 adds** ([ADR-0005](../architecture/decisions/ADR-0005-strategy-registry-and-versioned-configurations.md), [ADR-0006](../architecture/decisions/ADR-0006-observability-and-execution-traces.md), [ADR-0009](../architecture/decisions/ADR-0009-durable-usage-budgets-and-cost-accounting.md)):
- `rag_config_version`, the immutable, content-addressed registry, with the `legacy-unversioned` embedding profile; each row also carries `content_key`, its 64-bit hash prefix as a `BIGINT` (checked against the body);
- on `document_chunks`: `embedding_profile_key` (the profile's `content_key`), set to the legacy profile for every existing embedded chunk, and `source_start`/`source_end`, which stay `NULL` for existing chunks (their citations report the span as unavailable);
- `rag_trace`, `rag_trace_step`, `rag_usage_ledger` (append-only for `rag_reader`), and the definer function `rag_purge_traces(interval)`, which never deletes traces younger than one hour.

**What V5 adds** ([ADR-0007](../architecture/decisions/ADR-0007-identity-knowledge-base-scope-and-authorization.md)):
- `knowledge_base` with `kb-default` (OPEN); `kb_id` on `document_master` and `document_chunks`, `kb-default` for every existing row, with a composite foreign key that keeps each chunk in its document's knowledge base;
- `kb_grant`, `document_acl`, `rag_principal_role`, `audit_event`.

V5 records counts and digests of both tables before the change and fails (rolling back) if any differs afterwards; the migration log reports `V5: N documents and M chunks assigned to kb-default without content change`. Neither version changes any document, chunk text or vector.

**Manual rollback** (`rag-manual/rollback-v5.sql`, then `rag-manual/rollback-v4.sql`). Use it only if V5, or V4 and V5, must be removed.
1. **Preconditions:** both services stopped; a verified backup; a build without the version(s) being removed ready to deploy; `audit_event` exported (V5), and `rag_trace`/`rag_usage_ledger` exported if cost history or trace evidence is needed (V4).
2. **Run:** `psql` as `rag_migrator`, `SET ROLE rag_schema_owner`, then the script. Each runs in one transaction.
3. **Refusals (nothing is changed):**
   - `rollback-v5.sql`: a document belongs to a knowledge base other than `kb-default`, or a document has a document ACL. Removing V5 would make those documents readable by every reader, so the script refuses (access must never widen silently). Reassign or remove them deliberately first, or escalate;
   - `rollback-v4.sql`: V5 is still applied.
4. **Effect:**
   - Kept: documents, chunks and vectors (logical checksums unchanged).
   - Lost (V5): knowledge bases, grants, role assignments (only the bootstrap administrators remain), document ACLs (none, by precondition), the audit trail.
   - Lost (V4): registry rows, chunk provenance and spans, traces, the usage ledger.
   - Removed: the V5 (and V4) history rows. Full conformance then reports the missing objects, so this version of the services does not start; `rag-db.sh migrate` applies them again and the database conforms.

**Evidence:** `KnowledgeBaseScopeMigrationIT` (lossless upgrade of a populated V3 database; composite key; refusals change nothing; rollback V5→V4→V3 shape and forward again with unchanged checksums), `RegistryGrantsIT` (immutability, append-only grants, bounded purge, legacy profile identity), `IngestionIdentitySchemaIT` (V3 rollback after V5 and V4).

## 7. Interrupted or failed ingestion

- **Symptoms:** `PENDING` documents, or `RUNNING` jobs, after a crash. Neither is ever visible to retrieval.
- **Recovery:** start the ingestion service with `rag.ingestion.recover-on-startup=true` (the default). Startup recovery:
  - deletes `PENDING` documents, with their chunks cascading;
  - marks `RUNNING` jobs `FAILED` with class `INTERRUPTED` and `retryable = true`.
- **Single instance, enforced (REV-B2B-03, REV-B2B-03-R1).** The service takes the PostgreSQL session advisory lock
  `pg_try_advisory_lock(1380009801, 1)` (keys `RAGI`, 1) on a dedicated connection (the ownership session) at startup, before recovery. Every ingestion write runs on that session, so no write of an instance can commit after it lost the lock.
  - A second instance against the same database **fails to start** (`IngestionOwnershipException`, "another ingestion instance owns this database") and runs no recovery.
  - Who holds it: `SELECT pid, application_name, backend_start FROM pg_locks JOIN pg_stat_activity USING (pid) WHERE locktype = 'advisory' AND classid = 1380009801 AND objid = 1;` (application name `rag-ingestion-instance-lock`).
  - The lock is released when the instance stops (after its in-flight write transaction) or its session ends (crash, connection loss, `pg_terminate_backend`, or a write transaction idle longer than `rag.ingestion.instance-lock.transaction-timeout`, default 60s). PostgreSQL aborts the session's open transaction before it releases the lock. A heartbeat (`rag.ingestion.instance-lock.heartbeat-interval`, default 5s) detects a lost session: the instance then stops its file route and refuses all ingestion writes and provider calls (`OWNERSHIP_LOST`, retryable) until it is restarted. Restart it; its startup recovery cleans up.
  - To move ownership deliberately, stop the owner (or terminate its ownership session as above) and start the new instance; it acquires the lock and recovers.
  - Ownership cannot be disabled: `rag.ingestion.instance-lock.enabled` (any value, also as `RAG_INGESTION_INSTANCE_LOCK_ENABLED`) fails startup as an unknown key. `rag.ingestion.recover-on-startup=false` skips recovery only; the lock is still required. If the database is unreachable, the service does not start.
- **Retrying.** Put the file back into the input folder. The retry is a new job with the next attempt number, and is idempotent. Find the failure first:
  - the file in `failure/` (a unique `name-N.ext` if the name was taken);
  - the `ingestion_job` row with its failure class.
- **Evidence:**
  - `IngestionDatabaseIT.recoveryRemovesInterruptedStagingAndMarksRunningJobsInterrupted`;
  - `…aFailedRunLeavesNoRowsIsClassifiedRetryableAndItsRetryIsIdempotent`;
  - `…theRunningServiceOwnsTheSingleInstanceLockAndASecondInstanceFailsClosed`;
  - `IngestionOwnershipIT` (ownership, rejection, release, lost lock session and safe recovery, atomic publication, and the deterministic ownership-loss races of REV-B2B-03-R1);
  - `IngestionOwnershipEnforcementTest`, `HermeticIngestionOwnershipTest` (no configuration bypass, fail-closed entry points).

## 8. What is never done

- No blind `repair`: only `recover-v2`, with its preconditions.
- No `clean`, `down -v` or `prune`.
- No cleanup of resources this project did not create and label.
- No re-embedding, truncation or padding of vectors to make data fit.
- No upgrade of existing PostgreSQL servers or volumes.
