package com.learning.rag.ingestion;

import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Function;

/**
 * Enforces the single-instance ingestion boundary of ADR-0002 (REV-B2B-03, REV-B2B-03-R1). One ingestion
 * service instance per database owns ingestion; a second instance fails closed at startup and never runs
 * recovery.
 *
 * <h2>Mechanism: the ownership session is the write session</h2>
 * A PostgreSQL <em>session-level advisory lock</em> ({@code pg_try_advisory_lock(key1, key2)}) is taken on a
 * dedicated connection opened for it alone (not from the pool) and kept for the life of the instance: the
 * <em>ownership session</em>. Every ingestion write transaction runs <em>on that same session</em>
 * ({@link #inOwnedTransaction(Function)}), one at a time. Advisory locks need no privilege and no schema
 * object, and are released by the server only when the session unlocks them or ends.
 *
 * <h2>Safety argument (no stale-owner write can overlap a successor)</h2>
 * <ol>
 *   <li>A successor can acquire the lock only after this instance's ownership session has unlocked it or
 *       has ended. This instance unlocks only in {@link #close()}, which first waits for the in-flight write
 *       transaction (the session mutex) and marks the instance not owning, so no write is in flight and no
 *       new one can start.</li>
 *   <li>When the session ends abnormally (connection loss, {@code pg_terminate_backend}, server restart, the
 *       idle-in-transaction timeout below), PostgreSQL aborts the session's open transaction <em>before</em>
 *       it releases the session's locks (backend exit: {@code AbortOutOfAnyTransaction}, then
 *       {@code LockReleaseAll}). An uncommitted write of this instance therefore never survives into the
 *       period in which a successor holds the lock.</li>
 *   <li>A write transaction of this instance that committed before the session ended is fully visible to the
 *       successor's recovery, which starts only after acquiring the lock. Because publication and job
 *       completion are one transaction (REV-B2B-01), the successor sees either both (READY + SUCCEEDED, left
 *       alone by recovery) or neither (PENDING + RUNNING, recovered).</li>
 *   <li>After the session is gone, no further write of this instance can be admitted: there is no other
 *       write connection, and a statement on a dead session fails.</li>
 * </ol>
 * Hence commits of this instance and any successor's recovery are strictly ordered; they cannot interleave.
 * The in-transaction {@code pg_locks} check at the start of each write is defence in depth only (it detects
 * an unexpected unlock on the session); the guarantee comes from points 1 to 4, not from that check.
 *
 * <h2>Bounds</h2>
 * The ownership session carries {@code statement_timeout} and {@code idle_in_transaction_session_timeout}
 * ({@code rag.ingestion.instance-lock.transaction-timeout}), so a stuck write transaction is cancelled and a
 * client that stalls inside a transaction loses the session (and with it ownership: fail closed) instead of
 * blocking a successor forever. Write transactions stay short: no provider call ever runs inside one.
 * Writes are serialized on the one session; reads (duplicate lookup, job status) use the pool.
 *
 * <h2>Loss</h2>
 * A failed write whose session no longer holds the lock, or a failed heartbeat probe, marks the instance
 * lost: every further write is refused ({@code OWNERSHIP_LOST}), listeners run (the file route stops
 * consuming) and ownership is never re-acquired silently; the operator restarts the instance, whose startup
 * recovery then runs under a fresh lock. Cleanup of the interrupted work is left to that recovery.
 *
 * <p>This is not distributed ingestion orchestration: there is exactly one owner and no work sharing.
 */
@Slf4j
public class IngestionInstanceLock implements IngestionOwnership, AutoCloseable {

    /** First advisory lock key: "RAG" ingestion namespace. Positive, so it compares as an oid. */
    public static final int LOCK_KEY_NAMESPACE = 0x52414749; // 'RAGI'
    /** Second advisory lock key: the ingestion ownership lock. */
    public static final int LOCK_KEY_INGESTION = 1;
    /** Default bound of one write statement and of an idle in-transaction pause on the ownership session. */
    public static final Duration DEFAULT_TRANSACTION_TIMEOUT = Duration.ofSeconds(60);

    /** Is the lock still granted to {@code pid} in this database? */
    static final String HELD_BY_PID_SQL = "SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' "
            + "AND database = (SELECT oid FROM pg_database WHERE datname = current_database()) "
            + "AND classid = " + LOCK_KEY_NAMESPACE + " AND objid = " + LOCK_KEY_INGESTION
            + " AND objsubid = 2 AND granted AND pid = ?";

    private final String url;
    private final String username;
    private final String password;
    private final Duration heartbeatInterval;
    private final Duration transactionTimeout;
    private final List<Runnable> lossListeners = new CopyOnWriteArrayList<>();

    /** Guards the ownership session: acquisition, every write transaction, the heartbeat probe and release. */
    private final ReentrantLock session = new ReentrantLock(true);

    private Connection connection;
    private JdbcTemplate sessionJdbc;
    private TransactionTemplate sessionTx;
    private volatile int backendPid = -1;
    private volatile boolean owned;
    private volatile boolean lost;
    private ScheduledExecutorService heartbeat;

    public IngestionInstanceLock(String url, String username, String password, Duration heartbeatInterval) {
        this(url, username, password, heartbeatInterval, DEFAULT_TRANSACTION_TIMEOUT);
    }

    public IngestionInstanceLock(String url, String username, String password, Duration heartbeatInterval,
                                 Duration transactionTimeout) {
        if (heartbeatInterval == null || heartbeatInterval.isNegative() || heartbeatInterval.isZero()) {
            throw new IllegalArgumentException("rag.ingestion.instance-lock.heartbeat-interval must be positive");
        }
        if (transactionTimeout == null || transactionTimeout.toMillis() < 1 || transactionTimeout.toMillis() > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("rag.ingestion.instance-lock.transaction-timeout must be between 1ms and "
                    + Integer.MAX_VALUE + "ms");
        }
        this.url = url;
        this.username = username;
        this.password = password;
        this.heartbeatInterval = heartbeatInterval;
        this.transactionTimeout = transactionTimeout;
    }

    /**
     * Opens the ownership session and takes the lock, or fails closed. Idempotent while owned.
     *
     * @throws IngestionOwnershipException when another instance owns ingestion of this database, or the
     *                                     lock could not be taken
     */
    public void acquire() {
        session.lock();
        try {
            if (owned) {
                return;
            }
            if (lost) {
                throw new IngestionOwnershipException("ingestion ownership was lost; restart the instance");
            }
            Connection c = null;
            try {
                Properties props = new Properties();
                if (username != null) {
                    props.setProperty("user", username);
                }
                if (password != null) {
                    props.setProperty("password", password);
                }
                props.setProperty("ApplicationName", "rag-ingestion-instance-lock");
                props.setProperty("tcpKeepAlive", "true");
                c = DriverManager.getConnection(url, props);
                c.setAutoCommit(true);
                long timeoutMillis = transactionTimeout.toMillis();
                try (Statement s = c.createStatement()) {
                    // Session bounds (numeric literals, validated in the constructor).
                    s.execute("SET statement_timeout = " + timeoutMillis);
                    s.execute("SET idle_in_transaction_session_timeout = " + timeoutMillis);
                }
                boolean locked;
                int pid;
                try (PreparedStatement ps = c.prepareStatement("SELECT pg_try_advisory_lock(?, ?), pg_backend_pid()")) {
                    ps.setInt(1, LOCK_KEY_NAMESPACE);
                    ps.setInt(2, LOCK_KEY_INGESTION);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        locked = rs.getBoolean(1);
                        pid = rs.getInt(2);
                    }
                }
                if (!locked) {
                    Integer holder = holderPid(c);
                    c.close();
                    throw new IngestionOwnershipException("another ingestion instance owns this database (lock session pid "
                            + holder + "); this instance refuses to start (single-instance boundary, ADR-0002)");
                }
                SingleConnectionDataSource dataSource = new SingleConnectionDataSource(c, true);
                TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
                tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                connection = c;
                sessionJdbc = new JdbcTemplate(dataSource);
                sessionTx = tx;
                backendPid = pid;
                owned = true;
                startHeartbeat();
                log.info("Acquired the single-instance ingestion lock (ownership session pid {})", pid);
            } catch (SQLException e) {
                closeQuietly(c);
                throw new IngestionOwnershipException("the ingestion ownership lock could not be acquired", e);
            }
        } finally {
            session.unlock();
        }
    }

    private static Integer holderPid(Connection c) {
        try (PreparedStatement ps = c.prepareStatement("SELECT pid FROM pg_locks WHERE locktype = 'advisory' "
                + "AND classid = " + LOCK_KEY_NAMESPACE + " AND objid = " + LOCK_KEY_INGESTION + " AND objsubid = 2 "
                + "AND granted AND database = (SELECT oid FROM pg_database WHERE datname = current_database())");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getInt(1) : null;
        } catch (SQLException e) {
            return null;
        }
    }

    private void startHeartbeat() {
        heartbeat = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "ingestion-instance-lock-heartbeat");
            t.setDaemon(true);
            return t;
        });
        long millis = heartbeatInterval.toMillis();
        heartbeat.scheduleWithFixedDelay(this::probe, millis, millis, TimeUnit.MILLISECONDS);
    }

    /**
     * One heartbeat: checks on the ownership session itself that it still holds the lock. Skipped while a
     * write transaction uses the session (that transaction proves or disproves the session itself).
     */
    void probe() {
        if (!session.tryLock()) {
            return;
        }
        try {
            if (owned && !sessionHoldsLock()) {
                markLost("the ownership session no longer holds the ingestion lock (connection lost or terminated)");
            }
        } finally {
            session.unlock();
        }
    }

    /** Asks the ownership session, outside any transaction, whether it still holds the lock. Caller holds the mutex. */
    private boolean sessionHoldsLock() {
        Connection c = connection;
        if (c == null) {
            return false;
        }
        try (PreparedStatement ps = c.prepareStatement(HELD_BY_PID_SQL)) {
            ps.setQueryTimeout((int) Math.max(1, heartbeatInterval.toSeconds()));
            ps.setInt(1, backendPid);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getLong(1) == 1;
            }
        } catch (SQLException | RuntimeException e) {
            return false;
        }
    }

    /** Caller holds the mutex. */
    private void markLost(String reason) {
        if (!owned) {
            return;
        }
        owned = false;
        lost = true;
        log.error("Ingestion ownership LOST: {}. This instance stops ingesting; every further ingestion write is "
                + "refused. Restart the instance to recover.", reason);
        closeQuietly(connection);
        connection = null;
        sessionJdbc = null;
        sessionTx = null;
        if (heartbeat != null) {
            heartbeat.shutdown();
        }
        // Listeners (stopping the file route waits for in-flight work) run on their own thread, never
        // while the session mutex is held.
        Thread notifier = new Thread(() -> {
            for (Runnable listener : lossListeners) {
                try {
                    listener.run();
                } catch (RuntimeException e) {
                    log.warn("An ownership-loss listener failed", e);
                }
            }
        }, "ingestion-instance-lock-loss-listeners");
        notifier.setDaemon(true);
        notifier.start();
    }

    @Override
    public void onLoss(Runnable listener) {
        lossListeners.add(listener);
    }

    @Override
    public boolean owned() {
        return owned;
    }

    /** Whether ownership was lost after it had been acquired. */
    public boolean lost() {
        return lost;
    }

    /** The backend pid of the ownership session, or -1. */
    public int backendPid() {
        return backendPid;
    }

    @Override
    public void assertOwned() {
        if (!owned) {
            throw new IngestionOwnershipException(lost
                    ? "ingestion ownership was lost; the write is refused"
                    : "this instance does not own ingestion; the write is refused");
        }
    }

    /**
     * Runs {@code work} as one transaction on the ownership session (see the class comment for why this
     * excludes any overlap with a successor). Transactions are serialized; a nested call is refused.
     */
    @Override
    public <T> T inOwnedTransaction(Function<JdbcTemplate, T> work) {
        if (session.isHeldByCurrentThread()) {
            throw new IllegalStateException("nested ingestion write transactions are not supported");
        }
        session.lock();
        try {
            assertOwned();
            JdbcTemplate jdbc = sessionJdbc;
            try {
                return sessionTx.execute(status -> {
                    // Defence in depth: the session itself still holds the lock (detects an unexpected unlock).
                    Long held = jdbc.queryForObject(HELD_BY_PID_SQL, Long.class, backendPid);
                    if (held == null || held != 1L) {
                        throw new IngestionOwnershipException("the ownership session no longer holds the ingestion lock; "
                                + "the write is refused");
                    }
                    return work.apply(jdbc);
                });
            } catch (RuntimeException e) {
                if (!sessionHoldsLock()) {
                    markLost("a write transaction failed on an ownership session that no longer holds the lock ("
                            + e.getClass().getSimpleName() + ")");
                    if (e instanceof IngestionOwnershipException) {
                        throw e;
                    }
                    throw new IngestionOwnershipException("ingestion ownership was lost during the write; it did not "
                            + "commit, or (if the commit itself was interrupted) its outcome is decided by the job row", e);
                }
                throw e;
            }
        } finally {
            session.unlock();
        }
    }

    /**
     * Releases the lock and closes the ownership session. Waits for an in-flight write transaction; ownership
     * ends before the lock is released, so no write of this instance can follow the release.
     */
    @Override
    public void close() {
        session.lock();
        try {
            boolean wasOwned = owned;
            owned = false;
            if (heartbeat != null) {
                heartbeat.shutdownNow();
                heartbeat = null;
            }
            if (connection != null) {
                try (PreparedStatement ps = connection.prepareStatement("SELECT pg_advisory_unlock(?, ?)")) {
                    ps.setInt(1, LOCK_KEY_NAMESPACE);
                    ps.setInt(2, LOCK_KEY_INGESTION);
                    ps.execute();
                } catch (SQLException e) {
                    log.warn("Unlocking the ingestion lock failed; closing the session releases it: {}", e.getMessage());
                }
                closeQuietly(connection);
                connection = null;
                sessionJdbc = null;
                sessionTx = null;
            }
            if (wasOwned) {
                log.info("Released the single-instance ingestion lock");
            }
        } finally {
            session.unlock();
        }
    }

    private static void closeQuietly(Connection c) {
        if (c != null) {
            try {
                c.close();
            } catch (SQLException ignored) {
                // closing a broken ownership session; the server releases the lock with the session
            }
        }
    }
}
