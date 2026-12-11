# ADR-0002: Content identity and staged ingestion

- **Status:** Implemented in Batch 2B (M1.2). The owner's approval of HD-05 and of an additive V3 migration "in principle" is recorded in the Batch 2B execution package. This ADR records how the decision was implemented. **Not yet independently reviewed or accepted.**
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
   - Pass 2 streams it into the chunker and embeds the chunks in batches.

   Heap use is bounded by the batch size, not by the file size (AC-M1.2-07).
3. **Staging.** A document is inserted as `PENDING`. Its chunks are written batch by batch, each batch in its own short transaction, and the document is published `READY` in one statement. Retrieval reads only `READY` documents, so a partial document is never visible.
4. **No provider call inside a transaction.**
   - Every write is a `REQUIRES_NEW` `TransactionTemplate` call on a separate bean (`JdbcIngestionStore`), so there is no self-invocation.
   - The pipeline asserts that no transaction is active before it calls the embedder.
5. **Jobs.** `ingestion_job` holds one row per attempt: status, failure class, retryability, sanitised message, attempt number and correlation id.
   - On failure the staged document is deleted before the job is marked `FAILED`. A retry is therefore idempotent.
   - The ingestion role may insert and update job rows but not delete them; the reader role cannot see them.
6. **Concurrency.** The unique hash index decides races: a losing insert becomes a duplicate. While another job still holds the content `PENDING`, the second job fails with the retryable `DUPLICATE_IN_PROGRESS`.
7. **Recovery.** At startup (`rag.ingestion.recover-on-startup=true`):
   - every `PENDING` document is deleted, chunks cascading;
   - every `RUNNING` job is marked `FAILED`/`INTERRUPTED` (retryable).

## Consequences

- **Single instance.** Recovery assumes **one ingestion instance per database**. A second instance starting up would delete the first instance's in-flight staging. Multi-instance ingestion needs leases or heartbeats, and is out of scope.
- **Duplicates across pre-V3 data.** A file whose content matches a pre-V3 document (hash `NULL`) is ingested again, as a new document. This follows from the no-backfill decision.
- **Two extraction passes.** Each input is extracted twice. This costs CPU time, which is accepted in exchange for bounded memory.
- **Rollback.** The manual V3 rollback (`rag-manual/rollback-v3.sql`) refuses to run while any document is `PENDING` or any filename occurs twice. It keeps documents and chunks, but drops job rows, hashes and status. See [RECOVERY_RUNBOOK §6](../../database/RECOVERY_RUNBOOK.md#6-v3-ingestion-identity-and-job-records).

## Evidence

All evidence is synthetic, using disposable databases and fake embedders (HD-16):
- `IngestionIdentitySchemaIT` (7);
- `IngestionDatabaseIT` (13);
- `IngestionPipelineTest` (13);
- `HeapBoundedIngestionTest`;
- `CanonicalTextTest`.
