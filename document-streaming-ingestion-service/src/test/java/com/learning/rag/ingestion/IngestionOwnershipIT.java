package com.learning.rag.ingestion;

import com.learning.rag.processor.StreamingDocumentProcessor;
import com.learning.rag.service.StreamingChunkingService;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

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
 *   <li>REV-B2B-03-R1, deterministic ownership-loss races: barriers hold the stale owner <em>inside</em> its
 *       write transaction (after its ownership validation, before or after its writes) while its ownership
 *       session is terminated ({@code pg_terminate_backend(pid, timeout)} returns once the backend has
 *       exited) and a successor acquires ownership and recovers. The stale transaction can never commit after
 *       the successor took over, no PENDING document or RUNNING job is orphaned, a successor's active work is
 *       never removed, release waits for the in-flight transaction, the idle-in-transaction bound ends a
 *       stalled owner, and the provider is never called while the ownership session is in a transaction.
 *       Synchronization is by latches and database state, never by sleeping.</li>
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

    private static JdbcIngestionStore store(JdbcTemplate jdbc, IngestionOwnership ownership) {
        return new JdbcIngestionStore(jdbc, new DataSourceTransactionManager(jdbc.getDataSource()), ownership,
                TestEmbeddingProfiles.SYNTHETIC);
    }

    private static JdbcIngestionStore store(IngestionOwnership ownership) {
        return store(jdbc(), ownership);
    }

    /** Called around every update statement of an owned write transaction, on the writing thread. */
    interface UpdateHook {
        void at(String phase, String sql);
    }

    /**
     * The lock's ownership, with {@code hook} around each update of its write transactions (failure injection
     * and barriers). The intercepted template is bound to the same ownership-session transaction.
     */
    private static IngestionOwnership intercepted(IngestionInstanceLock lock, UpdateHook hook) {
        return new IngestionOwnership() {
            @Override
            public boolean owned() {
                return lock.owned();
            }

            @Override
            public void assertOwned() {
                lock.assertOwned();
            }

            @Override
            public <T> T inOwnedTransaction(Function<JdbcTemplate, T> work) {
                return lock.inOwnedTransaction(session -> work.apply(new JdbcTemplate(session.getDataSource()) {
                    @Override
                    public int update(String sql, Object... args) {
                        hook.at("before", sql);
                        int n = super.update(sql, args);
                        hook.at("after", sql);
                        return n;
                    }

                    @Override
                    public int update(String sql) {
                        hook.at("before", sql);
                        int n = super.update(sql);
                        hook.at("after", sql);
                        return n;
                    }

                    @Override
                    public <R> int[][] batchUpdate(String sql, java.util.Collection<R> batchArgs, int batchSize,
                                                   org.springframework.jdbc.core.ParameterizedPreparedStatementSetter<R> pss) {
                        hook.at("before", sql);
                        int[][] n = super.batchUpdate(sql, batchArgs, batchSize, pss);
                        hook.at("after", sql);
                        return n;
                    }
                }));
            }

            @Override
            public void onLoss(Runnable listener) {
                lock.onLoss(listener);
            }
        };
    }

    /** A one-shot barrier: the writer {@link #pass()}es (and waits), the test awaits it and then opens it. */
    static final class Barrier {
        private final CountDownLatch reached = new CountDownLatch(1);
        private final CountDownLatch release = new CountDownLatch(1);

        void pass() {
            reached.countDown();
            try {
                if (!release.await(60, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("barrier never opened");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }

        /** Waits until the writer is at the barrier; fails at once with the writer's own error if it ended first. */
        void awaitReached(Future<?> writer) throws Exception {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(60);
            while (!reached.await(50, TimeUnit.MILLISECONDS)) {
                if (writer.isDone()) {
                    writer.get(); // rethrows the writer's failure
                    throw new AssertionError("the writer ended without reaching the barrier");
                }
                assertThat(System.nanoTime()).as("the writer reached the barrier").isLessThan(deadline);
            }
        }

        void open() {
            release.countDown();
        }
    }

    /** Terminates the backend and returns only once it has exited (PostgreSQL 14+ timeout form). */
    private static void terminateAndWait(int pid) throws Exception {
        assertThat(rows("SELECT pg_terminate_backend(?, 30000)", pid)).as("backend %s exited", pid).containsExactly(List.of(true));
        assertThat(rows("SELECT count(*) FROM pg_stat_activity WHERE pid = ?", pid)).containsExactly(List.of(0L));
    }

    /** The cause chain contains an {@link IngestionOwnershipException}. */
    private static boolean ownershipFailure(Throwable failure) {
        for (Throwable t = failure; t != null; t = t.getCause()) {
            if (t instanceof IngestionOwnershipException) {
                return true;
            }
        }
        return false;
    }

    private static void assertNoOrphans() throws Exception {
        assertThat(rows("SELECT count(*) FROM document_master WHERE status = 'PENDING'")).as("no PENDING document").containsExactly(List.of(0L));
        assertThat(rows("SELECT count(*) FROM ingestion_job WHERE status = 'RUNNING'")).as("no RUNNING job").containsExactly(List.of(0L));
        assertThat(rows("SELECT count(*) FROM document_master d WHERE d.status = 'READY' AND d.content_hash IS NOT NULL "
                + "AND NOT EXISTS (SELECT 1 FROM ingestion_job j WHERE j.document_id = d.id AND j.status = 'SUCCEEDED')"))
                .as("every READY document has a SUCCEEDED job").containsExactly(List.of(0L));
        assertThat(rows("SELECT count(*) FROM document_chunks c WHERE NOT EXISTS (SELECT 1 FROM document_master d WHERE d.id = c.document_id)"))
                .containsExactly(List.of(0L));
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
        // The second instance cannot run startup recovery, and neither recovery nor a store exists without ownership ...
        assertThatThrownBy(() -> new IngestionRecovery(store(second), second).afterPropertiesSet())
                .isInstanceOf(IngestionOwnershipException.class);
        assertThatThrownBy(() -> new IngestionRecovery(store(second), null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> store((IngestionOwnership) null)).isInstanceOf(NullPointerException.class)
                .hasMessageContaining("ingestion ownership is mandatory");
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
        terminateAndWait(first.backendPid());

        // Writes of the former owner are refused inside their transactions, before the heartbeat noticed.
        assertThatThrownBy(() -> firstStore.insertChunks(interrupted.documentId(),
                List.of(new IngestionStore.ChunkRow(1, "more", UNIT, 1, "{}")))).isInstanceOf(IngestionOwnershipException.class);
        assertThat(rows("SELECT count(*) FROM document_chunks WHERE document_id = ?", interrupted.documentId()))
                .as("the refused batch rolled back").containsExactly(List.of(1L));
        assertThat(lossReported.await(20, TimeUnit.SECONDS)).as("the failed write or the heartbeat reported the loss").isTrue();
        assertThat(first.owned()).isFalse();
        assertThat(first.lost()).isTrue();
        assertThatThrownBy(() -> firstStore.publishAndComplete(interrupted.jobId(), interrupted.documentId(), 1, "{}"))
                .isInstanceOf(IngestionOwnershipException.class);

        // A successor owns the database and recovers the interrupted run.
        IngestionInstanceLock successor = lock();
        successor.acquire();
        JdbcIngestionStore successorStore = store(successor);
        IngestionRecovery recovery = new IngestionRecovery(successorStore, successor);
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
        IngestionOwnership failing = intercepted(owner, (phase, sql) -> {
            if ("before".equals(phase) && sql.contains("SET status = 'SUCCEEDED'")) {
                throw new org.springframework.dao.DataAccessResourceFailureException("synthetic failure completing the job");
            }
        });
        JdbcIngestionStore store = store(failing);
        Staged staged = stage(store, "rollback");

        assertThatThrownBy(() -> store.publishAndComplete(staged.jobId(), staged.documentId(), 1, "{}"))
                .isInstanceOf(org.springframework.dao.DataAccessResourceFailureException.class);

        assertThat(rows("SELECT status, total_chunks FROM document_master WHERE id = ?", staged.documentId()))
                .as("the document update rolled back with the failed job update").containsExactly(List.of("PENDING", 0));
        assertThat(rows("SELECT status FROM ingestion_job WHERE id = ?", staged.jobId())).containsExactly(List.of("RUNNING"));
        assertThat(store.jobStatus(staged.jobId())).contains("RUNNING");
        assertThat(owner.owned()).as("a failed transaction on a live ownership session keeps ownership").isTrue();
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

    // ------------------------------------------------------------------ REV-B2B-03-R1: ownership-loss races

    /** Runs {@code write} on its own thread; the test thread drives the race. */
    private static Future<?> onWriterThread(ExecutorService writer, Runnable write) {
        return writer.submit(write);
    }

    private static String state(int pid) throws Exception {
        List<List<Object>> r = rows("SELECT state FROM pg_stat_activity WHERE pid = ?", pid);
        return r.isEmpty() ? "gone" : (String) r.getFirst().getFirst();
    }

    @ParameterizedTest(name = "stale owner held {0}")
    @ValueSource(strings = {"after:INSERT INTO document_chunks", "before:UPDATE document_master SET status = 'READY'",
            "after:UPDATE document_master SET status = 'READY'", "after:UPDATE ingestion_job SET status = 'SUCCEEDED'"})
    void aStaleOwnerHeldInsideItsWriteTransactionNeverCommitsOnceASuccessorTookOverAndRecovered(String point) throws Exception {
        String phase = point.substring(0, point.indexOf(':'));
        String marker = point.substring(point.indexOf(':') + 1);
        boolean chunks = marker.startsWith("INSERT INTO document_chunks");
        IngestionInstanceLock stale = lock();
        stale.acquire();
        int stalePid = stale.backendPid();
        Staged staged = stage(store(stale), "stale-" + Math.abs(point.hashCode()));
        Barrier barrier = new Barrier();
        AtomicInteger hits = new AtomicInteger();
        AtomicInteger writerPid = new AtomicInteger(-1);
        JdbcIngestionStore staleStore = store(intercepted(stale, (p, sql) -> {
            if (p.equals(phase) && sql.startsWith(marker) && hits.getAndIncrement() == 0) {
                barrier.pass();
            }
        }));
        ExecutorService writer = Executors.newSingleThreadExecutor();
        try {
            // 1. Instance A enters a protected write transaction and passes its ownership validation.
            Future<?> write = onWriterThread(writer, () -> {
                if (chunks) {
                    staleStore.insertChunks(staged.documentId(), List.of(new IngestionStore.ChunkRow(1, "stale chunk", UNIT, 1, "{}")));
                } else {
                    staleStore.publishAndComplete(staged.jobId(), staged.documentId(), 1, "{}");
                }
            });
            barrier.awaitReached(write);
            // A is inside its write transaction (on whatever backend it writes; checked at the end).
            List<List<Object>> inTransaction = rows("SELECT pid FROM pg_stat_activity WHERE state = 'idle in transaction' "
                    + "AND datname = current_database() AND usename = ?", SchemaContract.ROLE_INGEST);
            assertThat(inTransaction).as("exactly one open write transaction of A").hasSize(1);
            writerPid.set((Integer) inTransaction.getFirst().getFirst());
            IngestionInstanceLock early = lock();
            assertThatThrownBy(early::acquire).as("nobody takes over while A's session lives")
                    .isInstanceOf(IngestionOwnershipException.class);

            // 2. Ownership is interrupted after A's validation: its session ends (the backend has exited).
            terminateAndWait(stalePid);

            // 3. Instance B acquires ownership and recovers.
            IngestionInstanceLock successor = lock();
            successor.acquire();
            IngestionRecovery recovery = new IngestionRecovery(store(successor), successor);
            recovery.afterPropertiesSet();
            assertThat(recovery.recovered()).as("A's work was uncommitted staging when B recovered").containsExactly(1, 1);
            Staged active = stage(store(successor), "successor-" + Math.abs(point.hashCode()));

            // 4. A resumes: its transaction can neither commit nor touch B's state.
            barrier.open();
            assertThatThrownBy(write::get).isInstanceOf(java.util.concurrent.ExecutionException.class)
                    .satisfies(e -> assertThat(ownershipFailure(e.getCause())).as("classified as ownership loss: %s", e.getCause()).isTrue());
            assertThat(stale.owned()).isFalse();
            assertThat(stale.lost()).isTrue();

            // 5. No stale write survived; recovery's outcome stands; B's active work is untouched.
            assertThat(rows("SELECT count(*) FROM document_master WHERE id = ?", staged.documentId())).containsExactly(List.of(0L));
            assertThat(rows("SELECT count(*) FROM document_chunks WHERE content = 'stale chunk'")).containsExactly(List.of(0L));
            assertThat(rows("SELECT status, failure_class FROM ingestion_job WHERE id = ?", staged.jobId()))
                    .containsExactly(List.of("FAILED", "INTERRUPTED"));
            assertThat(rows("SELECT status FROM document_master WHERE id = ?", active.documentId())).containsExactly(List.of("PENDING"));
            assertThat(rows("SELECT status FROM ingestion_job WHERE id = ?", active.jobId())).containsExactly(List.of("RUNNING"));

            // 6. A never silently re-acquires (restart required); B completes; nothing is orphaned.
            assertThatThrownBy(stale::acquire).hasMessageContaining("restart the instance");
            assertThatThrownBy(() -> staleStore.publishAndComplete(active.jobId(), active.documentId(), 1, "{}"))
                    .isInstanceOf(IngestionOwnershipException.class);
            store(successor).publishAndComplete(active.jobId(), active.documentId(), 1, "{}");
            assertNoOrphans();
            // Why: A's write transaction ran on its ownership session, which had to end before B could acquire.
            assertThat(writerPid.get()).as("A's write transaction ran on its ownership session").isEqualTo(stalePid);
        } finally {
            barrier.open();
            writer.shutdownNow();
        }
    }

    @Test
    void aStaleOwnersAdmittedRecoveryCannotDeleteTheActiveWorkOfAValidSuccessor() throws Exception {
        IngestionInstanceLock stale = lock();
        stale.acquire();
        int stalePid = stale.backendPid();
        Barrier barrier = new Barrier();
        JdbcIngestionStore staleStore = store(intercepted(stale, (p, sql) -> {
            if ("before".equals(p) && sql.startsWith("DELETE FROM document_master WHERE status = 'PENDING'")) {
                barrier.pass();
            }
        }));
        ExecutorService writer = Executors.newSingleThreadExecutor();
        try {
            // A's recovery transaction is admitted (ownership validated) and held before its DELETE.
            Future<?> staleRecovery = onWriterThread(writer, staleStore::recoverInterrupted);
            barrier.awaitReached(staleRecovery);
            terminateAndWait(stalePid);

            // B owns ingestion and has active staging when A's recovery resumes.
            IngestionInstanceLock successor = lock();
            successor.acquire();
            Staged active = stage(store(successor), "successor-active");
            barrier.open();
            assertThatThrownBy(staleRecovery::get).satisfies(e -> assertThat(ownershipFailure(e.getCause())).isTrue());

            assertThat(rows("SELECT status FROM document_master WHERE id = ?", active.documentId())).containsExactly(List.of("PENDING"));
            assertThat(rows("SELECT count(*) FROM document_chunks WHERE document_id = ?", active.documentId())).containsExactly(List.of(1L));
            assertThat(rows("SELECT status FROM ingestion_job WHERE id = ?", active.jobId())).containsExactly(List.of("RUNNING"));
            // Neither the former owner nor a third instance can run recovery against B's work.
            assertThatThrownBy(staleStore::recoverInterrupted).isInstanceOf(IngestionOwnershipException.class);
            IngestionInstanceLock third = lock();
            assertThatThrownBy(third::acquire).isInstanceOf(IngestionOwnershipException.class);
            assertThatThrownBy(() -> new IngestionRecovery(store(third), third).afterPropertiesSet())
                    .isInstanceOf(IngestionOwnershipException.class);
            assertThat(rows("SELECT status FROM document_master WHERE id = ?", active.documentId())).containsExactly(List.of("PENDING"));

            store(successor).publishAndComplete(active.jobId(), active.documentId(), 1, "{}");
            assertNoOrphans();
        } finally {
            barrier.open();
            writer.shutdownNow();
        }
    }

    @Test
    void releaseWaitsForTheInFlightTransactionAndTheSuccessorSeesItsCommittedResult() throws Exception {
        IngestionInstanceLock owner = lock();
        owner.acquire();
        int ownerPid = owner.backendPid();
        Staged staged = stage(store(owner), "release");
        Barrier barrier = new Barrier();
        JdbcIngestionStore ownerStore = store(intercepted(owner, (p, sql) -> {
            if ("after".equals(p) && sql.startsWith("UPDATE ingestion_job SET status = 'SUCCEEDED'")) {
                barrier.pass();
            }
        }));
        ExecutorService writer = Executors.newSingleThreadExecutor();
        Thread closer = new Thread(owner::close, "release-during-write");
        try {
            Future<?> publish = onWriterThread(writer,
                    () -> ownerStore.publishAndComplete(staged.jobId(), staged.documentId(), 1, "{}"));
            barrier.awaitReached(publish);
            closer.start();
            // The release blocks on the ownership session until the in-flight transaction ends.
            await().atMost(Duration.ofSeconds(30)).until(() -> closer.getState() == Thread.State.WAITING);
            assertThat(rows("SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' AND granted AND pid = ?", ownerPid))
                    .as("the lock is still held while the transaction is in flight").containsExactly(List.of(1L));
            IngestionInstanceLock successor = lock();
            assertThatThrownBy(successor::acquire).isInstanceOf(IngestionOwnershipException.class);

            barrier.open();
            publish.get(30, TimeUnit.SECONDS);
            closer.join(30_000);
            assertThat(closer.isAlive()).isFalse();
            assertThat(owner.owned()).isFalse();
            assertThat(rows("SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' AND classid = ?",
                    (long) IngestionInstanceLock.LOCK_KEY_NAMESPACE)).containsExactly(List.of(0L));

            // The successor takes over after the release and leaves the committed publication alone.
            successor.acquire();
            IngestionRecovery recovery = new IngestionRecovery(store(successor), successor);
            recovery.afterPropertiesSet();
            assertThat(recovery.recovered()).containsExactly(0, 0);
            assertThat(rows("SELECT d.status, j.status FROM document_master d JOIN ingestion_job j ON j.document_id = d.id "
                    + "WHERE d.id = ?", staged.documentId())).containsExactly(List.of("READY", "SUCCEEDED"));
            assertNoOrphans();
        } finally {
            barrier.open();
            writer.shutdownNow();
            closer.join(30_000);
        }
    }

    @Test
    void aStalledOwnerIsEndedByTheIdleInTransactionBoundAndCannotBlockOrOverlapASuccessor() throws Exception {
        // A long heartbeat, so only the server-side bound (1 s idle in transaction) can end the session.
        IngestionInstanceLock stalled = new IngestionInstanceLock(DisposablePostgres.url(Server.PG17, database),
                SchemaContract.ROLE_INGEST, DisposablePostgres.rolePassword(SchemaContract.ROLE_INGEST),
                Duration.ofMinutes(5), Duration.ofSeconds(1));
        locks.add(stalled);
        stalled.acquire();
        int stalledPid = stalled.backendPid();
        Staged staged = stage(store(stalled), "stalled");
        Barrier barrier = new Barrier();
        JdbcIngestionStore stalledStore = store(intercepted(stalled, (p, sql) -> {
            if ("after".equals(p) && sql.startsWith("UPDATE document_master SET status = 'READY'")) {
                barrier.pass();
            }
        }));
        ExecutorService writer = Executors.newSingleThreadExecutor();
        try {
            Future<?> publish = onWriterThread(writer,
                    () -> stalledStore.publishAndComplete(staged.jobId(), staged.documentId(), 1, "{}"));
            barrier.awaitReached(publish);
            // The client stalls inside its transaction; the server ends the session at the bound (a condition on
            // the database, not a sleep), aborting the transaction and releasing the lock.
            await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(100))
                    .until(() -> "gone".equals(state(stalledPid)));

            IngestionInstanceLock successor = lock();
            successor.acquire();
            IngestionRecovery recovery = new IngestionRecovery(store(successor), successor);
            recovery.afterPropertiesSet();
            assertThat(recovery.recovered()).containsExactly(1, 1);

            barrier.open();
            assertThatThrownBy(publish::get).satisfies(e -> assertThat(ownershipFailure(e.getCause())).isTrue());
            assertThat(stalled.lost()).isTrue();
            assertThat(rows("SELECT count(*) FROM document_master WHERE id = ?", staged.documentId())).containsExactly(List.of(0L));
            assertThat(rows("SELECT status, failure_class FROM ingestion_job WHERE id = ?", staged.jobId()))
                    .containsExactly(List.of("FAILED", "INTERRUPTED"));
            assertNoOrphans();
        } finally {
            barrier.open();
            writer.shutdownNow();
        }
    }

    @Test
    void theProviderIsNeverCalledWhileTheOwnershipSessionIsInATransaction(@TempDir Path dir) throws Exception {
        // A long heartbeat: a probe running at the moment of a provider call would show the session "active".
        IngestionInstanceLock owner = new IngestionInstanceLock(DisposablePostgres.url(Server.PG17, database),
                SchemaContract.ROLE_INGEST, DisposablePostgres.rolePassword(SchemaContract.ROLE_INGEST), Duration.ofMinutes(5));
        locks.add(owner);
        owner.acquire();
        int ownerPid = owner.backendPid();
        List<String> sessionStates = new java.util.concurrent.CopyOnWriteArrayList<>();
        AtomicInteger calls = new AtomicInteger();
        TextEmbedder embedder = text -> {
            calls.incrementAndGet();
            assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
            try {
                sessionStates.add(state(ownerPid));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            return UNIT;
        };
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            text.append("Paragraph ").append(i).append(": synthetic text for the provider-outside-transaction check.\n\n");
        }
        Path file = Files.writeString(dir.resolve("provider.md"), text);
        IngestionPipeline pipeline = new IngestionPipeline(store(owner), new StreamingDocumentProcessor(),
                new StreamingChunkingService(), embedder, new JsonMapper(), 2);

        IngestionResult result = pipeline.ingest(file.toFile(), "provider.md", "md", "provider");

        assertThat(result.status()).isEqualTo(IngestionResult.Status.SUCCEEDED);
        assertThat(result.chunkCount()).isGreaterThan(2);
        assertThat(calls.get()).isEqualTo(result.chunkCount());
        assertThat(sessionStates).as("the ownership session was idle (no open transaction) at every provider call")
                .hasSize(result.chunkCount()).containsOnly("idle");
        assertThat(rows("SELECT d.status, j.status FROM document_master d JOIN ingestion_job j ON j.document_id = d.id "
                + "WHERE d.id = ?", result.documentId())).containsExactly(List.of("READY", "SUCCEEDED"));
        assertNoOrphans();
    }
}
