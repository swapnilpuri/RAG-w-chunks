package com.learning.rag.ingestion;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

/** In-memory {@link IngestionStore} for unit tests: same state rules as the database (unique hash, PENDING/READY). */
class InMemoryIngestionStore implements IngestionStore {

    record Doc(String id, String filename, String hash, String status, int totalChunks) {
    }

    record Job(String id, String filename, String status, IngestionFailureClass failureClass, String hash,
               String documentId, int attempt, String message) {
    }

    final Map<String, Doc> documents = new LinkedHashMap<>();
    final Map<String, List<ChunkRow>> chunks = new LinkedHashMap<>();
    final Map<String, Job> jobs = new LinkedHashMap<>();
    /** Called before each insertChunks; may throw to simulate a database failure. */
    Consumer<String> beforeInsert = id -> { };
    /** Set to keep only counts (heap test). */
    boolean discardChunkRows;
    long insertedChunks;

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
        String id = UUID.randomUUID().toString();
        documents.put(id, new Doc(id, filename, contentHash, "PENDING", 0));
        chunks.put(id, new ArrayList<>());
        return Optional.of(id);
    }

    @Override
    public synchronized void insertChunks(String documentId, List<ChunkRow> rows) {
        beforeInsert.accept(documentId);
        insertedChunks += rows.size();
        if (!discardChunkRows) {
            chunks.get(documentId).addAll(rows);
        }
    }

    @Override
    public synchronized void publish(String documentId, int totalChunks, String metadataJson) {
        Doc d = documents.get(documentId);
        if (d == null || !"PENDING".equals(d.status())) {
            throw new IllegalStateException("not pending");
        }
        documents.put(documentId, new Doc(d.id(), d.filename(), d.hash(), "READY", totalChunks));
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
    public synchronized void finishJob(String jobId, IngestionResult.Status status, String documentId, int chunkCount) {
        Job j = jobs.get(jobId);
        jobs.put(jobId, new Job(j.id(), j.filename(), status.name(), null, j.hash(), documentId, j.attempt(), null));
    }

    @Override
    public synchronized void failJob(String jobId, IngestionFailureClass failureClass, String message, String documentId) {
        Job j = jobs.get(jobId);
        jobs.put(jobId, new Job(j.id(), j.filename(), "FAILED", failureClass, j.hash(), documentId, j.attempt(), message));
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
