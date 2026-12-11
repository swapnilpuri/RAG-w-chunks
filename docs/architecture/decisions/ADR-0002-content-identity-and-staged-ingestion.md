# ADR-0002: Content identity and staged ingestion

- **Status:** Implemented in Batch 2B (M1.2); corrected after the consolidated independent review (REV-B2B-01 atomic completion, REV-B2B-02 pass-2 digest, REV-B2B-03 enforced single instance). The owner's approval of HD-05 and of an additive V3 migration "in principle" is recorded in the Batch 2B execution package. This ADR records how the decision was implemented. **Not yet independently reviewed or accepted.**
- **Date:** 2026-12-10
- **Findings / decisions:**
  - **Findings:** DEF-008, DEF-009, DEF-010, DEF-012;
  - **Decisions:** HD-05, HD-16.

## Context

Before this change the ingestion service had four problems:
- It identified documents by **filename**, with UNIQUE(filename). The same content under two names was stored twice. Changed content under the same name was rejected or skipped.
- It wrote a document and its chunks in **one long transaction**, opened through Spring self-invocation, and called the embedding provider **inside** that transaction.
- It recorded empty documents as successful, with zero chunks.
- It kept no job records, so a failure could not be classified or retried.

## Decision

1. **Identity is content.** The identity is the SHA-256 (lower-case hex) of the *canonical extracted text*: BOM and NUL removed, line endings normalised, whitespace runs capped, text trimmed.
   - `document_master.content_hash` is unique when present, through a partial unique index.
   - Identical content is a duplicate whatever its filename. The job is `SKIPPED_DUPLICATE`, with no provider call.
   - Changed content under a reused filename is a separate document, so UNIQUE(filename) is dropped.
   - Documents that existed before V3 keep `content_hash = NULL`. There is **no backfill**, and they are never compared. Versioning (superseding an earlier document) is deferred to M6.1.
2. **The text is read twice and never held whole.**
   - Pass 1 streams the extracted text into the digest.
   - Pass 2 streams it into the chunker and embeds the chunks in batches. It also streams it through a second SHA-256 (REV-B2B-02).
   - Before publication, the pass-2 digest (hash and length of the whole text) must equal the pass-1 digest. Otherwise the run fails with the retryable `CONTENT_CHANGED` and nothing is published. The persisted chunks are therefore exactly the content that the identity hash describes, even if the file or a non-deterministic extractor changed the text between the passes.

   Heap use is bounded by the batch size, not by the file size (AC-M1.2-07). No copy of the text is kept for the comparison.
3. **Staging.** A document is inserted as `PENDING`. Its chunks are written batch by batch, each batch in its own short transaction. Retrieval reads only `READY` documents, so a partial document is never visible.
   - **Atomic completion (REV-B2B-01).** Publication (`PENDING` to `READY`, final chunk count) and job completion (`RUNNING` to `SUCCEEDED`) happen in **one** short transaction (`IngestionStore.publishAndComplete`). There is no provider call inside it.
   - Every state transition validates its affected row count: exactly one document row, one job row, and the written chunk rows matching the count. Any mismatch rolls the whole transaction back, so a `READY` document always has a `SUCCEEDED` owning job.
   - If the outcome of that commit is unknown (for example the connection broke during commit), the job row decides: `SUCCEEDED` means it committed.
4. **No provider call inside a transaction.**
   - Every write is one explicit transaction on a separate bean (`JdbcIngestionStore`), run on the ownership session (§8), so there is no self-invocation.
   - The pipeline asserts that no transaction is active before it calls the embedder.
5. **Jobs.** `ingestion_job` holds one row per attempt: status, failure class, retryability, sanitised message, attempt number and correlation id.
   - On failure the staged document is deleted before the job is marked `FAILED`. A retry is therefore idempotent.
   - The ingestion role may insert and update job rows but not delete them; the reader role cannot see them.
6. **Concurrency.** The unique hash index decides races: a losing insert becomes a duplicate. While another job still holds the content `PENDING`, the second job fails with the retryable `DUPLICATE_IN_PROGRESS`.
7. **Recovery.** At startup (`rag.ingestion.recover-on-startup=true`):
   - every `PENDING` document is deleted, chunks cascading;
   - every `RUNNING` job is marked `FAILED`/`INTERRUPTED` (retryable).
8. **Single-instance boundary, enforced (REV-B2B-03, REV-B2B-03-R1).** The single-instance assumption is enforced, not just documented, and cannot be configured away.
   - At startup, after the configuration and schema checks and before recovery and the file route, the service takes a PostgreSQL **session-level advisory lock** (`pg_try_advisory_lock(0x52414749, 1)`). It holds the lock on a dedicated connection, the **ownership session** (not a pool connection), for its whole life.
   - A second instance cannot take the lock. It fails to start (fail closed) and never runs recovery, so it cannot delete the first instance's in-flight staging. An unreachable database also fails startup.
   - **Every ingestion write (progress and cleanup) runs on the ownership session itself** (`IngestionOwnership.inOwnedTransaction`), one short transaction at a time. Reads (duplicate lookup, job status) use the pool.
   - **Why this excludes stale-owner overlap.** A successor can take the lock only after the ownership session unlocked it (orderly shutdown, which first waits for the in-flight transaction and ends ownership) or ended. When a session ends, PostgreSQL aborts its open transaction *before* it releases its locks. So a stale owner's write either committed before the successor acquired the lock (and recovery then sees it; publication is atomic, so `READY`+`SUCCEEDED` or nothing) or is aborted; it can never commit after the successor took over, and a stale owner has no other connection to write on. A `pg_locks` check at the start of each write transaction remains as defence in depth only (REV-B2B-03-R1 replaced the former pool-connection fence, whose check could not cover the interval up to commit).
   - **Bounds.** The ownership session has `statement_timeout` and `idle_in_transaction_session_timeout` (`rag.ingestion.instance-lock.transaction-timeout`, default 60s). A client stalled inside a transaction loses its session, and with it ownership, instead of blocking a successor indefinitely.
   - If the session is lost (crash, connection loss, termination, the idle bound), the server releases the lock. The instance refuses every further write and provider call and stops its file route (`OWNERSHIP_LOST`, retryable); it is never silently re-acquired. Its interrupted work is cleaned up by the next owner's recovery.
   - **No configuration bypass.** There is no property that disables ownership: the former `rag.ingestion.instance-lock.enabled` is rejected at startup as an unknown key, and `rag.ingestion.recover-on-startup=false` skips recovery only. Hermetic tests (no database) replace the ownership bean with a refusing test double from the test sources only.
   - The lock is advisory and needs no schema object or privilege. It is not distributed orchestration: there is one owner and no work sharing. Writes of the one instance are serialized on its ownership session.

## Consequences

- **Single instance (enforced since REV-B2B-03).** One ingestion instance per database owns ingestion. A second instance fails closed at startup instead of deleting the first instance's in-flight staging. Running several *active* instances (work sharing) is still out of scope and would need distributed orchestration.
- **Duplicates across pre-V3 data.** A file whose content matches a pre-V3 document (hash `NULL`) is ingested again, as a new document. This follows from the no-backfill decision.
- **Two extraction passes.** Each input is extracted twice. This costs CPU time, which is accepted in exchange for bounded memory.
- **Rollback.** The manual V3 rollback (`rag-manual/rollback-v3.sql`) refuses to run while any document is `PENDING` or any filename occurs twice. It keeps documents and chunks, but drops job rows, hashes and status. See [RECOVERY_RUNBOOK §6](../../database/RECOVERY_RUNBOOK.md#6-v3-ingestion-identity-and-job-records).

## Evidence

All evidence is synthetic, using disposable databases and fake embedders (HD-16):
- `IngestionIdentitySchemaIT` (7);
- `IngestionDatabaseIT` (14);
- `IngestionOwnershipIT` (14, REV-B2B-01/03/03-R1, deterministic ownership-loss races included);
- `IngestionOwnershipEnforcementTest` (6) and `HermeticIngestionOwnershipTest` (2) (REV-B2B-03-R1, no configuration bypass);
- `IngestionPipelineTest` (24, REV-B2B-01/02/03-R1 included);
- `HeapBoundedIngestionTest`;
- `CanonicalTextTest`.
