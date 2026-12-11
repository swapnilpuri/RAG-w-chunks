package com.learning.rag.ingestion;

import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Single-instance ingestion ownership and atomic publication against a disposable PostgreSQL 17 database
 * (REV-B2B-01, REV-B2B-03; ADR-0002, AC-M1.2-06). Never a developer database; no provider is involved.
 *
 * <ul>
 *   <li>The first instance owns ingestion; a second instance is rejected (fail closed) and can neither
 *       acquire the lock nor run recovery, so the first instance's active staging is preserved.</li>
 *   <li>Releasing the lock lets the next instance take over.</li>
 *   <li>When the owner's lock session is lost (terminated), every further write of that instance is
 *       refused in its transaction, the heartbeat reports the loss, and a successor recovers safely.</li>
 *   <li>Publication and job completion commit together (same transaction id) or not at all; every state
 *       transition validates its row count.</li>
 * </ul>
 */
@Timeout(120)
class IngestionOwnershipIT {

    private static String database;
    private static final float[] UNIT = unit();

    private final List<IngestionInstanceLock> locks = new ArrayList<>();

    @BeforeAll
    static void createDatabase() throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("ingest_owner");
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    @BeforeEach
    @AfterEach
    void clean() throws Exception {
        locks.forEach(IngestionInstanceLock::close);
        locks.clear();
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement()) {
            s.execute("DELETE FROM document_master WHERE content_hash IS NOT NULL");
            s.execute("DELETE FROM ingestion_job");
        }
    }

    private static float[] unit() {
        float[] v = new float[SchemaContract.EMBEDDING_DIMENSIONS];
        v[0] = 1f;
        return v;
    }

    private IngestionInstanceLock lock() {
        IngestionInstanceLock lock = new IngestionInstanceLock(DisposablePostgres.url(Server.PG17, database),
                SchemaContract.ROLE_INGEST, DisposablePostgres.rolePassword(SchemaContract.ROLE_INGEST), Duration.ofMillis(200));
        locks.add(lock);
        return lock;
    }

    private static JdbcTemplate jdbc() {
        return new JdbcTemplate(new DriverManagerDataSource(DisposablePostgres.url(Server.PG17, database),
                SchemaContract.ROLE_INGEST, DisposablePostgres.rolePassword(SchemaContract.ROLE_INGEST)));
    }

    private static JdbcIngestionStore store(JdbcTemplate jdbc, IngestionInstanceLock lock) {
        return new JdbcIngestionStore(jdbc, new DataSourceTransactionManager(jdbc.getDataSource()), lock);
    }

    private static JdbcIngestionStore store(IngestionInstanceLock lock) {
        return store(jdbc(), lock);
    }

    private static ObjectProvider<IngestionInstanceLock> provider(IngestionInstanceLock lock) {
        DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
        if (lock != null) {
            factory.registerSingleton("lock", lock);
        }
        return factory.getBeanProvider(IngestionInstanceLock.class);
    }

    private static List<List<Object>> rows(String sql, Object... params) throws Exception {
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            List<List<Object>> out = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                int n = rs.getMetaData().getColumnCount();
                while (rs.next()) {
                    List<Object> row = new ArrayList<>();
                    for (int i = 1; i <= n; i++) {
                        row.add(rs.getObject(i));
                    }
                    out.add(row);
                }
            }
            return out;
        }
    }

    /** A staged ingestion as an active run leaves it: RUNNING job, PENDING document, one written chunk. */
    private record Staged(String jobId, String documentId) {
    }

    private static Staged stage(IngestionStore store, String tag) {
        String job = store.startJob("corr-" + tag, tag + ".md", "md");
        String hash = String.format("%064x", Math.abs((long) tag.hashCode()) + 1);
        store.recordHash(job, hash);
        String doc = store.createPendingDocument(tag + ".md", "md", hash, "{}").orElseThrow();
        store.insertChunks(doc, List.of(new IngestionStore.ChunkRow(0, "text of " + tag, UNIT, 2, "{}")));
        return new Staged(job, doc);
    }

    // ------------------------------------------------------------------ REV-B2B-03: ownership

    @Test
    void theFirstInstanceOwnsIngestionAndASecondInstanceIsRejectedWithoutTouchingTheActiveIngestion() throws Exception {
        IngestionInstanceLock first = lock();
        first.acquire();
        assertThat(first.owned()).isTrue();
        assertThat(rows("SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' AND classid = ? AND objid = ? AND pid = ?",
                (long) IngestionInstanceLock.LOCK_KEY_NAMESPACE, (long) IngestionInstanceLock.LOCK_KEY_INGESTION, first.backendPid()))
                .containsExactly(List.of(1L));
        Staged active = stage(store(first), "active");

        IngestionInstanceLock second = lock();
        assertThatThrownBy(second::acquire).isInstanceOf(IngestionOwnershipException.class)
                .hasMessageContaining("another ingestion instance owns this database");
        assertThat(second.owned()).isFalse();
        // The second instance cannot run startup recovery, with or without its lock bean ...
        assertThatThrownBy(() -> new IngestionRecovery(store(second), provider(second)).afterPropertiesSet())
                .isInstanceOf(IngestionOwnershipException.class);
        assertThatThrownBy(() -> new IngestionRecovery(store(second), provider(null)).afterPropertiesSet())
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("requires the single-instance ingestion lock");
        // ... nor any fenced write, recovery included.
        assertThatThrownBy(() -> store(second).recoverInterrupted()).isInstanceOf(IngestionOwnershipException.class);
        assertThatThrownBy(() -> store(second).startJob("c", "x.md", "md")).isInstanceOf(IngestionOwnershipException.class);

        assertThat(rows("SELECT status FROM document_master WHERE id = ?", active.documentId())).containsExactly(List.of("PENDING"));
        assertThat(rows("SELECT status FROM ingestion_job WHERE id = ?", active.jobId())).containsExactly(List.of("RUNNING"));
        assertThat(rows("SELECT count(*) FROM document_chunks WHERE document_id = ?", active.documentId())).containsExactly(List.of(1L));

        // The owner completes its ingestion normally.
        store(first).publishAndComplete(active.jobId(), active.documentId(), 1, "{}");
        assertThat(rows("SELECT status FROM document_master WHERE id = ?", active.documentId())).containsExactly(List.of("READY"));
        assertThat(rows("SELECT status FROM ingestion_job WHERE id = ?", active.jobId())).containsExactly(List.of("SUCCEEDED"));
    }

    @Test
    void releasingOwnershipLetsTheNextInstanceTakeOverAndFencesTheFormerOwner() throws Exception {
        IngestionInstanceLock first = lock();
        first.acquire();
        JdbcIngestionStore firstStore = store(first);
        first.close();
        assertThat(first.owned()).isFalse();
        assertThat(rows("SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' AND classid = ?",
                (long) IngestionInstanceLock.LOCK_KEY_NAMESPACE)).containsExactly(List.of(0L));
        assertThatThrownBy(() -> firstStore.startJob("c", "after-release.md", "md")).isInstanceOf(IngestionOwnershipException.class);

        IngestionInstanceLock next = lock();
        next.acquire();
        assertThat(next.owned()).isTrue();
        assertThat(store(next).startJob("c", "next.md", "md")).isNotBlank();
        assertThatThrownBy(first::acquire).as("a closed lock is not silently re-acquired while another owns it")
                .isInstanceOf(IngestionOwnershipException.class);
    }

    @Test
    void aLostLockSessionFencesEveryWriteAndASuccessorRecoversSafely() throws Exception {
        IngestionInstanceLock first = lock();
        CountDownLatch lossReported = new CountDownLatch(1);
        first.onLoss(lossReported::countDown);
        first.acquire();
        JdbcIngestionStore firstStore = store(first);
        Staged interrupted = stage(firstStore, "interrupted");

        // Connection loss of the lock session (here: terminated by the administrator).
        assertThat(rows("SELECT pg_terminate_backend(?)", first.backendPid())).containsExactly(List.of(true));

        // Writes of the former owner are refused inside their transactions, before the heartbeat noticed.
        assertThatThrownBy(() -> firstStore.insertChunks(interrupted.documentId(),
                List.of(new IngestionStore.ChunkRow(1, "more", UNIT, 1, "{}")))).isInstanceOf(IngestionOwnershipException.class);
        assertThat(rows("SELECT count(*) FROM document_chunks WHERE document_id = ?", interrupted.documentId()))
                .as("the refused batch rolled back").containsExactly(List.of(1L));
        assertThat(lossReported.await(20, TimeUnit.SECONDS)).as("the heartbeat or the fence reported the loss").isTrue();
        assertThat(first.owned()).isFalse();
        assertThat(first.lost()).isTrue();
        assertThatThrownBy(() -> firstStore.publishAndComplete(interrupted.jobId(), interrupted.documentId(), 1, "{}"))
                .isInstanceOf(IngestionOwnershipException.class);

        // A successor owns the database and recovers the interrupted run.
        IngestionInstanceLock successor = lock();
        successor.acquire();
        JdbcIngestionStore successorStore = store(successor);
        IngestionRecovery recovery = new IngestionRecovery(successorStore, provider(successor));
        recovery.afterPropertiesSet();
        assertThat(recovery.recovered()).containsExactly(1, 1);
        assertThat(rows("SELECT count(*) FROM document_master WHERE id = ?", interrupted.documentId())).containsExactly(List.of(0L));
        assertThat(rows("SELECT status, failure_class, retryable FROM ingestion_job WHERE id = ?", interrupted.jobId()))
                .containsExactly(List.of("FAILED", "INTERRUPTED", true));

        // The former owner can still neither publish nor complete anything ...
        assertThatThrownBy(() -> firstStore.publishAndComplete(interrupted.jobId(), interrupted.documentId(), 1, "{}"))
                .isInstanceOf(IngestionOwnershipException.class);
        assertThat(rows("SELECT count(*) FROM document_master WHERE status = 'READY' AND content_hash IS NOT NULL"))
                .containsExactly(List.of(0L));
        // ... and the retry under the new owner is idempotent: one READY document, a SUCCEEDED job.
        Staged retry = stage(successorStore, "interrupted");
        successorStore.publishAndComplete(retry.jobId(), retry.documentId(), 1, "{}");
        assertThat(rows("SELECT count(*), min(status) FROM document_master WHERE filename = 'interrupted.md'"))
                .containsExactly(List.of(1L, "READY"));
        assertThat(rows("SELECT status FROM ingestion_job WHERE id = ?", retry.jobId())).containsExactly(List.of("SUCCEEDED"));
    }

    // ------------------------------------------------------------------ REV-B2B-01: atomic publication

    @Test
    void publicationAndJobCompletionCommitInOneTransaction() throws Exception {
        IngestionInstanceLock owner = lock();
        owner.acquire();
        JdbcIngestionStore store = store(owner);
        Staged staged = stage(store, "atomic");

        store.publishAndComplete(staged.jobId(), staged.documentId(), 1, "{\"totalChunks\":1}");

        List<List<Object>> xids = rows("SELECT (SELECT xmin::text FROM document_master WHERE id = ?), "
                + "(SELECT xmin::text FROM ingestion_job WHERE id = ?)", staged.documentId(), staged.jobId());
        assertThat(xids.getFirst().get(0)).as("both rows were last written by the same transaction")
                .isEqualTo(xids.getFirst().get(1));
        assertThat(rows("SELECT d.status, d.total_chunks, j.status, j.document_id, j.chunk_count FROM document_master d "
                + "JOIN ingestion_job j ON j.document_id = d.id WHERE d.id = ?", staged.documentId()))
                .containsExactly(List.of("READY", 1, "SUCCEEDED", staged.documentId(), 1));
    }

    @Test
    void aFailureWhileCompletingTheJobRollsBackThePublication() throws Exception {
        IngestionInstanceLock owner = lock();
        owner.acquire();
        JdbcTemplate failing = new JdbcTemplate(jdbc().getDataSource()) {
            @Override
            public int update(String sql, Object... args) {
                if (sql.contains("SET status = 'SUCCEEDED'")) {
                    throw new org.springframework.dao.DataAccessResourceFailureException("synthetic failure completing the job");
                }
                return super.update(sql, args);
            }
        };
        JdbcIngestionStore store = store(failing, owner);
        Staged staged = stage(store, "rollback");

        assertThatThrownBy(() -> store.publishAndComplete(staged.jobId(), staged.documentId(), 1, "{}"))
                .isInstanceOf(org.springframework.dao.DataAccessResourceFailureException.class);

        assertThat(rows("SELECT status, total_chunks FROM document_master WHERE id = ?", staged.documentId()))
                .as("the document update rolled back with the failed job update").containsExactly(List.of("PENDING", 0));
        assertThat(rows("SELECT status FROM ingestion_job WHERE id = ?", staged.jobId())).containsExactly(List.of("RUNNING"));
        assertThat(store.jobStatus(staged.jobId())).contains("RUNNING");
    }

    @Test
    void transitionsValidateTheirRowCountsAndNeverPublishForATerminalJob() throws Exception {
        IngestionInstanceLock owner = lock();
        owner.acquire();
        JdbcIngestionStore store = store(owner);

        // The owning job is no longer RUNNING: nothing is published.
        Staged late = stage(store, "late");
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement()) {
            s.execute("UPDATE ingestion_job SET status = 'FAILED', failure_class = 'INTERRUPTED', retryable = true, "
                    + "finished_at = CURRENT_TIMESTAMP WHERE id = '" + late.jobId() + "'");
        }
        assertThatThrownBy(() -> store.publishAndComplete(late.jobId(), late.documentId(), 1, "{}"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("is no longer RUNNING");
        assertThat(rows("SELECT status FROM document_master WHERE id = ?", late.documentId())).containsExactly(List.of("PENDING"));
        assertThatThrownBy(() -> store.failJob(late.jobId(), IngestionFailureClass.INTERNAL_ERROR, "x", null))
                .as("an already terminal job is not silently re-failed").isInstanceOf(IllegalStateException.class);

        // A chunk count that does not match the written rows: nothing is published.
        Staged mismatch = stage(store, "mismatch");
        assertThatThrownBy(() -> store.publishAndComplete(mismatch.jobId(), mismatch.documentId(), 2, "{}"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("chunk rows");
        assertThat(rows("SELECT status FROM document_master WHERE id = ?", mismatch.documentId())).containsExactly(List.of("PENDING"));
        assertThat(rows("SELECT status FROM ingestion_job WHERE id = ?", mismatch.jobId())).containsExactly(List.of("RUNNING"));

        // A duplicate can only point at a READY document; a removed document takes no chunks.
        assertThatThrownBy(() -> store.completeAsDuplicate(mismatch.jobId(), mismatch.documentId()))
                .isInstanceOf(IllegalStateException.class);
        assertThat(store.discardPending(mismatch.documentId())).isTrue();
        assertThatThrownBy(() -> store.insertChunks(mismatch.documentId(),
                List.of(new IngestionStore.ChunkRow(1, "orphan", UNIT, 1, "{}")))).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> store.publishAndComplete(mismatch.jobId(), mismatch.documentId(), 1, "{}"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(rows("SELECT count(*) FROM document_chunks WHERE content = 'orphan'")).containsExactly(List.of(0L));
        assertThat(store.jobStatus("no-such-job")).isEmpty();
    }
}
