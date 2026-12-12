package com.learning.rag.ingestion;

import com.rag.learning.core.registry.ContentAddressedId;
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
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * JDBC implementation of {@link IngestionStore} (Batch 2B, DEF-008). Plain JDBC instead of JPA keeps no
 * entity in a persistence context, so memory does not grow with the document. Each method runs in its own
 * short transaction (explicit; no {@code @Transactional} self-invocation).
 *
 * <p><b>Ownership (REV-B2B-03-R1).</b> Every write, progress and cleanup alike, runs through
 * {@link IngestionOwnership#inOwnedTransaction}, that is on the ownership session of the single-instance
 * lock, so it can only commit while this instance owns ingestion (see {@link IngestionInstanceLock}). The
 * ownership is mandatory: there is no unfenced write path. Reads ({@link #findByHash}, {@link #jobStatus})
 * use the pool; they change nothing.
 */
@Component
@Slf4j
public class JdbcIngestionStore implements IngestionStore {

    static final int MAX_FAILURE_MESSAGE = 500;

    /** Pool connection, for reads only. */
    private final JdbcTemplate jdbc;
    private final TransactionTemplate tx;
    /** The single-instance ownership; every write runs on its session. Never null. */
    private final IngestionOwnership ownership;
    /** The embedding profile recorded with every stored vector (ADR-0005, FR-EMB-004). Never null. */
    private final ContentAddressedId embeddingProfile;

    public JdbcIngestionStore(JdbcTemplate jdbc, PlatformTransactionManager transactionManager, IngestionOwnership ownership,
                              ContentAddressedId embeddingProfile) {
        this.jdbc = jdbc;
        this.tx = new TransactionTemplate(transactionManager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.ownership = Objects.requireNonNull(ownership,
                "ingestion ownership is mandatory: ingestion never writes without the single-instance lock (ADR-0002)");
        this.embeddingProfile = Objects.requireNonNull(embeddingProfile, "embedding profile");
        if (embeddingProfile.kind() != ContentAddressedId.Kind.EMBEDDING) {
            throw new IllegalArgumentException("not an embedding profile: " + embeddingProfile);
        }
    }

    /** One owned write transaction; {@code w} is bound to the ownership session's transaction. */
    private <T> T write(Function<JdbcTemplate, T> work) {
        return ownership.inOwnedTransaction(work);
    }

    private void writeVoid(Consumer<JdbcTemplate> work) {
        ownership.inOwnedTransaction(w -> {
            work.accept(w);
            return null;
        });
    }

    @Override
    public void requireOwnership() {
        ownership.assertOwned();
    }

    private static void requireOne(int updated, String what) {
        if (updated != 1) {
            throw new IllegalStateException(what + " (" + updated + " rows affected, expected 1)");
        }
    }

    @Override
    public String startJob(String correlationId, String filename, String fileType) {
        String id = UUID.randomUUID().toString();
        writeVoid(w -> {
            requireOne(w.update("INSERT INTO " + SchemaContract.JOB_TABLE
                    + " (id, correlation_id, filename, file_type, status) VALUES (?, ?, ?, ?, 'RUNNING')",
                    id, correlationId, filename, fileType), "job " + id + " was not recorded");
        });
        return id;
    }

    @Override
    public int recordHash(String jobId, String contentHash) {
        return write(w -> {
            requireOne(w.update("UPDATE " + SchemaContract.JOB_TABLE + " SET content_hash = ?, attempt = 1 + (SELECT count(*) FROM "
                    + SchemaContract.JOB_TABLE + " j WHERE j.content_hash = ? AND j.status = 'FAILED' AND j.id <> ?) "
                    + "WHERE id = ? AND status = 'RUNNING'", contentHash, contentHash, jobId, jobId),
                    "job " + jobId + " is no longer RUNNING; its hash was not recorded");
            Integer attempt = w.queryForObject("SELECT attempt FROM " + SchemaContract.JOB_TABLE + " WHERE id = ?",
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
            writeVoid(w -> {
                requireOne(w.update("INSERT INTO document_master (id, filename, file_type, total_chunks, "
                        + "metadata, ingested_at, content_hash, status) VALUES (?, ?, ?, 0, CAST(? AS jsonb), LOCALTIMESTAMP, ?, '"
                        + SchemaContract.DOCUMENT_STATUS_PENDING + "')", id, filename, fileType, metadataJson, contentHash),
                        "document " + id + " was not staged");
            });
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
        writeVoid(w -> {
            // The document must still be PENDING (not removed by a successor's recovery, not published):
            // lock its row for the rest of this transaction so recovery cannot delete it under the batch.
            Integer pending = w.query("SELECT 1 FROM document_master WHERE id = ? AND status = '"
                    + SchemaContract.DOCUMENT_STATUS_PENDING + "' FOR SHARE", rs -> rs.next() ? 1 : 0, documentId);
            requireOne(pending == null ? 0 : pending, "document " + documentId + " is no longer PENDING; chunks not written");
            // The profile is registered (immutable, content-addressed, idempotent) in the same owned transaction.
            // A different id with the same 64-bit content key (a hash-prefix collision) fails the unique key loudly.
            w.update("INSERT INTO rag_config_version (id, kind, name, body, body_sha256, content_key) "
                            + "VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (id) DO NOTHING", embeddingProfile.id(),
                    embeddingProfile.kind().name(), embeddingProfile.name(), embeddingProfile.canonicalBody(),
                    embeddingProfile.bodySha256(), embeddingProfile.contentKey());
            int[][] counts = w.batchUpdate("INSERT INTO document_chunks (id, document_id, chunk_index, content, "
                        + "embedding, token_count, metadata, created_at, embedding_profile_key, source_start, source_end) "
                        + "VALUES (?, ?, ?, ?, ?, ?, CAST(? AS jsonb), LOCALTIMESTAMP, ?, ?, ?)",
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
                    ps.setLong(8, embeddingProfile.contentKey());
                    if (row.sourceStart() == null || row.sourceEnd() == null) {
                        ps.setNull(9, Types.BIGINT);
                        ps.setNull(10, Types.BIGINT);
                    } else {
                        ps.setLong(9, row.sourceStart());
                        ps.setLong(10, row.sourceEnd());
                    }
                });
            int written = 0;
            for (int[] batch : counts) {
                for (int c : batch) {
                    written += c < 0 ? 1 : c; // SUCCESS_NO_INFO (-2) counts as one row; failures throw
                }
            }
            if (written != chunks.size()) {
                throw new IllegalStateException("document " + documentId + ": " + written + " of " + chunks.size()
                        + " chunk rows written");
            }
        });
    }

    @Override
    public void publishAndComplete(String jobId, String documentId, int totalChunks, String metadataJson) {
        writeVoid(w -> {
            Integer chunkRows = w.queryForObject("SELECT count(*) FROM document_chunks WHERE document_id = ?",
                    Integer.class, documentId);
            if (chunkRows == null || chunkRows != totalChunks) {
                throw new IllegalStateException("document " + documentId + " has " + chunkRows + " chunk rows, expected "
                        + totalChunks + "; not published");
            }
            requireOne(w.update("UPDATE document_master SET status = '" + SchemaContract.DOCUMENT_STATUS_READY
                    + "', total_chunks = ?, metadata = CAST(? AS jsonb) WHERE id = ? AND status = '"
                    + SchemaContract.DOCUMENT_STATUS_PENDING + "'", totalChunks, metadataJson, documentId),
                    "document " + documentId + " is no longer PENDING; not published");
            requireOne(w.update("UPDATE " + SchemaContract.JOB_TABLE + " SET status = 'SUCCEEDED', document_id = ?, "
                    + "chunk_count = ?, finished_at = CURRENT_TIMESTAMP WHERE id = ? AND status = 'RUNNING'",
                    documentId, totalChunks, jobId),
                    "job " + jobId + " is no longer RUNNING; document " + documentId + " not published");
        });
    }

    @Override
    public boolean discardPending(String documentId) {
        Integer deleted = write(w -> w.update("DELETE FROM document_master WHERE id = ? AND status = '"
                + SchemaContract.DOCUMENT_STATUS_PENDING + "'", documentId));
        return deleted != null && deleted > 0;
    }

    @Override
    public void completeAsDuplicate(String jobId, String documentId) {
        writeVoid(w -> {
            requireOne(w.update("UPDATE " + SchemaContract.JOB_TABLE + " SET status = 'SKIPPED_DUPLICATE', document_id = ?, "
                    + "chunk_count = 0, finished_at = CURRENT_TIMESTAMP WHERE id = ? AND status = 'RUNNING' "
                    + "AND EXISTS (SELECT 1 FROM document_master WHERE id = ? AND status = '"
                    + SchemaContract.DOCUMENT_STATUS_READY + "')", documentId, jobId, documentId),
                    "job " + jobId + " is no longer RUNNING or document " + documentId + " is not READY");
        });
    }

    @Override
    public void failJob(String jobId, IngestionFailureClass failureClass, String message, String documentId) {
        String bounded = message == null ? null
                : message.length() > MAX_FAILURE_MESSAGE ? message.substring(0, MAX_FAILURE_MESSAGE) : message;
        writeVoid(w -> requireOne(w.update("UPDATE " + SchemaContract.JOB_TABLE + " SET status = 'FAILED', "
                + "failure_class = ?, retryable = ?, failure_message = ?, document_id = coalesce(?, document_id), "
                + "finished_at = CURRENT_TIMESTAMP WHERE id = ? AND status = 'RUNNING'",
                failureClass.name(), failureClass.retryable(), bounded, documentId, jobId),
                "job " + jobId + " is no longer RUNNING; failure not recorded"));
    }

    @Override
    public Optional<String> jobStatus(String jobId) {
        return tx.execute(s -> jdbc.query("SELECT status FROM " + SchemaContract.JOB_TABLE + " WHERE id = ?",
                rs -> rs.next() ? Optional.of(rs.getString(1)) : Optional.<String>empty(), jobId));
    }

    /**
     * Startup recovery. It runs on the ownership session, so only the instance that owns ingestion can run
     * it, and only after every transaction of a former owner has committed or been aborted; it can never
     * remove a live owner's staging (REV-B2B-03, REV-B2B-03-R1).
     */
    @Override
    public int[] recoverInterrupted() {
        return write(w -> {
            int documents = w.update("DELETE FROM document_master WHERE status = '" + SchemaContract.DOCUMENT_STATUS_PENDING + "'");
            int jobs = w.update("UPDATE " + SchemaContract.JOB_TABLE + " SET status = 'FAILED', failure_class = ?, "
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
