package com.learning.rag.ingestion;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * In-memory {@link IngestionStore} for unit tests: same state rules as the database (unique hash,
 * PENDING/READY, row-count validated transitions, publication and job completion as one atomic step).
 */
class InMemoryIngestionStore implements IngestionStore {

    record Doc(String id, String filename, String hash, String status, int totalChunks) {
    }

    record Job(String id, String filename, String status, IngestionFailureClass failureClass, String hash,
               String documentId, int attempt, String message) {
    }

    final Map<String, Doc> documents = new LinkedHashMap<>();
    final Map<String, List<ChunkRow>> chunks = new LinkedHashMap<>();
    final Map<String, Job> jobs = new LinkedHashMap<>();
    /** Every document metadata JSON passed to the store, in call order. */
    final List<String> metadataWritten = new ArrayList<>();
    /** Called before each insertChunks; may throw to simulate a database failure. */
    Consumer<String> beforeInsert = id -> { };
    /** Called inside publishAndComplete before any change; may throw (the transaction then rolls back). */
    Consumer<String> beforePublish = id -> { };
    /** Called inside publishAndComplete after the document became READY, before the job is completed. */
    Consumer<String> midPublish = id -> { };
    /** When set, publishAndComplete commits and then throws (ambiguous commit outcome). */
    RuntimeException afterCommit;
    /** Number of publishAndComplete calls (successful or not). */
    int publishCalls;
    /** Set to keep only counts (heap test). */
    boolean discardChunkRows;
    long insertedChunks;

    /** Ownership of this (test) instance; when false, requireOwnership and every write refuse. */
    volatile boolean owned = true;
    /** Number of requireOwnership calls. */
    int ownershipChecks;

    @Override
    public synchronized void requireOwnership() {
        ownershipChecks++;
        if (!owned) {
            throw new IngestionOwnershipException("test store: this instance does not own ingestion");
        }
    }

    @Override
    public synchronized String startJob(String correlationId, String filename, String fileType) {
        String id = UUID.randomUUID().toString();
        jobs.put(id, new Job(id, filename, "RUNNING", null, null, null, 1, null));
        return id;
    }

    @Override
    public synchronized int recordHash(String jobId, String contentHash) {
        int attempt = 1 + (int) jobs.values().stream()
                .filter(j -> contentHash.equals(j.hash()) && "FAILED".equals(j.status())).count();
        Job j = jobs.get(jobId);
        if (!"RUNNING".equals(j.status())) {
            throw new IllegalStateException("job no longer RUNNING");
        }
        jobs.put(jobId, new Job(j.id(), j.filename(), j.status(), null, contentHash, null, attempt, null));
        return attempt;
    }

    @Override
    public synchronized Optional<ExistingDocument> findByHash(String contentHash) {
        return documents.values().stream().filter(d -> contentHash.equals(d.hash()))
                .map(d -> new ExistingDocument(d.id(), d.status())).findFirst();
    }

    @Override
    public synchronized Optional<String> createPendingDocument(String filename, String fileType, String contentHash,
                                                               String metadataJson) {
        if (findByHash(contentHash).isPresent()) {
            return Optional.empty();
        }
        metadataWritten.add(metadataJson);
        String id = UUID.randomUUID().toString();
        documents.put(id, new Doc(id, filename, contentHash, "PENDING", 0));
        chunks.put(id, new ArrayList<>());
        return Optional.of(id);
    }

    @Override
    public synchronized void insertChunks(String documentId, List<ChunkRow> rows) {
        beforeInsert.accept(documentId);
        Doc d = documents.get(documentId);
        if (d == null || !"PENDING".equals(d.status())) {
            throw new IllegalStateException("document no longer PENDING");
        }
        insertedChunks += rows.size();
        if (!discardChunkRows) {
            chunks.get(documentId).addAll(rows);
        }
    }

    @Override
    public synchronized void publishAndComplete(String jobId, String documentId, int totalChunks, String metadataJson) {
        publishCalls++;
        metadataWritten.add(metadataJson);
        // Concurrent activity (or a failure) before this transaction starts.
        beforePublish.accept(documentId);
        // One transaction: on any failure, both rows are restored.
        Map<String, Doc> docsBefore = new LinkedHashMap<>(documents);
        Map<String, Job> jobsBefore = new LinkedHashMap<>(jobs);
        try {
            Doc d = documents.get(documentId);
            if (d == null || !"PENDING".equals(d.status())) {
                throw new IllegalStateException("document no longer PENDING");
            }
            if (!discardChunkRows && chunks.get(documentId).size() != totalChunks) {
                throw new IllegalStateException("chunk rows do not match");
            }
            documents.put(documentId, new Doc(d.id(), d.filename(), d.hash(), "READY", totalChunks));
            midPublish.accept(documentId);
            Job j = jobs.get(jobId);
            if (j == null || !"RUNNING".equals(j.status())) {
                throw new IllegalStateException("job no longer RUNNING");
            }
            jobs.put(jobId, new Job(j.id(), j.filename(), "SUCCEEDED", null, j.hash(), documentId, j.attempt(), null));
        } catch (RuntimeException e) {
            documents.clear();
            documents.putAll(docsBefore);
            jobs.clear();
            jobs.putAll(jobsBefore);
            throw e;
        }
        if (afterCommit != null) {
            RuntimeException e = afterCommit;
            afterCommit = null;
            throw e;
        }
    }

    @Override
    public synchronized boolean discardPending(String documentId) {
        Doc d = documents.get(documentId);
        if (d != null && "PENDING".equals(d.status())) {
            documents.remove(documentId);
            chunks.remove(documentId);
            return true;
        }
        return false;
    }

    @Override
    public synchronized void completeAsDuplicate(String jobId, String documentId) {
        Job j = jobs.get(jobId);
        Doc d = documents.get(documentId);
        if (j == null || !"RUNNING".equals(j.status()) || d == null || !"READY".equals(d.status())) {
            throw new IllegalStateException("job no longer RUNNING or document not READY");
        }
        jobs.put(jobId, new Job(j.id(), j.filename(), "SKIPPED_DUPLICATE", null, j.hash(), documentId, j.attempt(), null));
    }

    @Override
    public synchronized void failJob(String jobId, IngestionFailureClass failureClass, String message, String documentId) {
        Job j = jobs.get(jobId);
        if (j == null || !"RUNNING".equals(j.status())) {
            throw new IllegalStateException("job no longer RUNNING");
        }
        jobs.put(jobId, new Job(j.id(), j.filename(), "FAILED", failureClass, j.hash(), documentId, j.attempt(), message));
    }

    @Override
    public synchronized Optional<String> jobStatus(String jobId) {
        return Optional.ofNullable(jobs.get(jobId)).map(Job::status);
    }

    @Override
    public synchronized int[] recoverInterrupted() {
        int docs = 0;
        for (Doc d : List.copyOf(documents.values())) {
            if ("PENDING".equals(d.status())) {
                discardPending(d.id());
                docs++;
            }
        }
        int js = 0;
        for (Job j : List.copyOf(jobs.values())) {
            if ("RUNNING".equals(j.status())) {
                failJob(j.id(), IngestionFailureClass.INTERRUPTED, "interrupted", null);
                js++;
            }
        }
        return new int[] {docs, js};
    }
}
