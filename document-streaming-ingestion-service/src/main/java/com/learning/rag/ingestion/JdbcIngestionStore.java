package com.learning.rag.ingestion;

import com.rag.learning.db.contract.EmbeddingVectors;
import com.rag.learning.db.contract.SchemaContract;
import lombok.extern.slf4j.Slf4j;
import org.postgresql.util.PGobject;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * JDBC implementation of {@link IngestionStore} (Batch 2B, DEF-008). Plain JDBC instead of JPA keeps no
 * entity in a persistence context, so memory does not grow with the document. Each method runs in its own
 * short transaction ({@link TransactionTemplate}, explicit; no {@code @Transactional} self-invocation).
 */
@Component
@Slf4j
public class JdbcIngestionStore implements IngestionStore {

    static final int MAX_FAILURE_MESSAGE = 500;

    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;

    public JdbcIngestionStore(JdbcTemplate jdbc, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public String startJob(String correlationId, String filename, String fileType) {
        String id = UUID.randomUUID().toString();
        tx.executeWithoutResult(s -> jdbc.update("INSERT INTO " + SchemaContract.JOB_TABLE
                + " (id, correlation_id, filename, file_type, status) VALUES (?, ?, ?, ?, 'RUNNING')",
                id, correlationId, filename, fileType));
        return id;
    }

    @Override
    public int recordHash(String jobId, String contentHash) {
        return tx.execute(s -> {
            jdbc.update("UPDATE " + SchemaContract.JOB_TABLE + " SET content_hash = ?, attempt = 1 + (SELECT count(*) FROM "
                    + SchemaContract.JOB_TABLE + " j WHERE j.content_hash = ? AND j.status = 'FAILED' AND j.id <> ?) "
                    + "WHERE id = ?", contentHash, contentHash, jobId, jobId);
            Integer attempt = jdbc.queryForObject("SELECT attempt FROM " + SchemaContract.JOB_TABLE + " WHERE id = ?",
                    Integer.class, jobId);
            return attempt == null ? 1 : attempt;
        });
    }

    @Override
    public Optional<ExistingDocument> findByHash(String contentHash) {
        return tx.execute(s -> jdbc.query("SELECT id, status FROM document_master WHERE content_hash = ?",
                rs -> rs.next() ? Optional.of(new ExistingDocument(rs.getString(1), rs.getString(2))) : Optional.empty(),
                contentHash));
    }

    @Override
    public Optional<String> createPendingDocument(String filename, String fileType, String contentHash, String metadataJson) {
        String id = UUID.randomUUID().toString();
        try {
            tx.executeWithoutResult(s -> jdbc.update("INSERT INTO document_master (id, filename, file_type, total_chunks, "
                    + "metadata, ingested_at, content_hash, status) VALUES (?, ?, ?, 0, CAST(? AS jsonb), LOCALTIMESTAMP, ?, '"
                    + SchemaContract.DOCUMENT_STATUS_PENDING + "')", id, filename, fileType, metadataJson, contentHash));
            return Optional.of(id);
        } catch (DuplicateKeyException e) {
            return Optional.empty();
        }
    }

    @Override
    public void insertChunks(String documentId, List<ChunkRow> chunks) {
        if (chunks.isEmpty()) {
            return;
        }
        tx.executeWithoutResult(s -> jdbc.batchUpdate("INSERT INTO document_chunks (id, document_id, chunk_index, content, "
                        + "embedding, token_count, metadata, created_at) VALUES (?, ?, ?, ?, ?, ?, CAST(? AS jsonb), LOCALTIMESTAMP)",
                chunks, chunks.size(), (ps, row) -> {
                    ps.setString(1, UUID.randomUUID().toString());
                    ps.setString(2, documentId);
                    ps.setInt(3, row.index());
                    ps.setString(4, row.content());
                    ps.setObject(5, vector(row.embedding()));
                    ps.setInt(6, row.tokenCount());
                    if (row.metadataJson() == null) {
                        ps.setNull(7, Types.VARCHAR);
                    } else {
                        ps.setString(7, row.metadataJson());
                    }
                }));
    }

    @Override
    public void publish(String documentId, int totalChunks, String metadataJson) {
        tx.executeWithoutResult(s -> {
            int updated = jdbc.update("UPDATE document_master SET status = '" + SchemaContract.DOCUMENT_STATUS_READY
                    + "', total_chunks = ?, metadata = CAST(? AS jsonb) WHERE id = ? AND status = '"
                    + SchemaContract.DOCUMENT_STATUS_PENDING + "'", totalChunks, metadataJson, documentId);
            if (updated != 1) {
                throw new IllegalStateException("document " + documentId + " is no longer PENDING; not published");
            }
        });
    }

    @Override
    public boolean discardPending(String documentId) {
        Integer deleted = tx.execute(s -> jdbc.update("DELETE FROM document_master WHERE id = ? AND status = '"
                + SchemaContract.DOCUMENT_STATUS_PENDING + "'", documentId));
        return deleted != null && deleted > 0;
    }

    @Override
    public void finishJob(String jobId, IngestionResult.Status status, String documentId, int chunkCount) {
        tx.executeWithoutResult(s -> jdbc.update("UPDATE " + SchemaContract.JOB_TABLE + " SET status = ?, document_id = ?, "
                + "chunk_count = ?, finished_at = CURRENT_TIMESTAMP WHERE id = ? AND status = 'RUNNING'",
                status.name(), documentId, chunkCount, jobId));
    }

    @Override
    public void failJob(String jobId, IngestionFailureClass failureClass, String message, String documentId) {
        String bounded = message == null ? null
                : message.length() > MAX_FAILURE_MESSAGE ? message.substring(0, MAX_FAILURE_MESSAGE) : message;
        tx.executeWithoutResult(s -> jdbc.update("UPDATE " + SchemaContract.JOB_TABLE + " SET status = 'FAILED', "
                + "failure_class = ?, retryable = ?, failure_message = ?, document_id = coalesce(?, document_id), "
                + "finished_at = CURRENT_TIMESTAMP WHERE id = ? AND status = 'RUNNING'",
                failureClass.name(), failureClass.retryable(), bounded, documentId, jobId));
    }

    @Override
    public int[] recoverInterrupted() {
        return tx.execute(s -> {
            int documents = jdbc.update("DELETE FROM document_master WHERE status = '" + SchemaContract.DOCUMENT_STATUS_PENDING + "'");
            int jobs = jdbc.update("UPDATE " + SchemaContract.JOB_TABLE + " SET status = 'FAILED', failure_class = ?, "
                    + "retryable = true, failure_message = 'the service stopped while this job was running', "
                    + "finished_at = CURRENT_TIMESTAMP WHERE status = 'RUNNING'", IngestionFailureClass.INTERRUPTED.name());
            return new int[] {documents, jobs};
        });
    }

    private static PGobject vector(float[] embedding) throws SQLException {
        PGobject o = new PGobject();
        o.setType("vector");
        o.setValue(EmbeddingVectors.toPgVectorText(embedding));
        return o;
    }
}
