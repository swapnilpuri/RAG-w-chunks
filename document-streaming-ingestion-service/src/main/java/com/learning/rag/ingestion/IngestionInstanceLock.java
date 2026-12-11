package com.learning.rag.ingestion;

import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Duration;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Enforces the single-instance ingestion boundary of ADR-0002 (REV-B2B-03). One ingestion service instance
 * per database owns ingestion; a second instance fails closed at startup and never runs recovery.
 *
 * <p>Mechanism: a PostgreSQL <em>session-level advisory lock</em> ({@code pg_try_advisory_lock(key1, key2)})
 * held on a dedicated connection that is opened for the lock alone (not taken from the pool) and kept for
 * the life of the instance. Advisory locks are per database, need no privilege and no schema object, and
 * the server releases them when the session ends, so a crashed instance never leaves a stale owner.
 *
 * <p>Ownership is checked at three points, so it holds for the whole protected interval:
 * <ol>
 *   <li><b>Startup.</b> {@link #acquire()} fails closed with {@link IngestionOwnershipException} when another
 *       session holds the lock. Startup recovery runs only after acquisition.</li>
 *   <li><b>Every progress write.</b> {@link #verifyInTransaction(JdbcTemplate)} runs inside the store's
 *       write transaction and checks in {@code pg_locks} that the lock is still granted to this instance's
 *       lock session (by backend pid). If the lock session has gone (connection loss, server restart,
 *       {@code pg_terminate_backend}), the write fails and its transaction rolls back. Together with
 *       row-count validated, single-transaction publication this means a successor's recovery can never
 *       interleave with a write of this instance in a way that leaves a READY document with a failed or
 *       running job: either the write committed first (the successor then sees READY/SUCCEEDED rows and
 *       leaves them alone) or the successor deleted the PENDING document first (the write then fails).</li>
 *   <li><b>Heartbeat.</b> The lock connection is probed periodically; on loss the instance marks itself
 *       not owning, logs an error and notifies its listeners (the file route stops consuming). Ownership is
 *       never re-acquired silently: the operator restarts the instance, whose startup recovery then runs
 *       under a fresh lock.</li>
 * </ol>
 * Shutdown ({@link #close()}) marks the instance not owning <em>before</em> it unlocks, so no write of
 * this instance can pass the fence after the lock is released.
 *
 * <p>This is not distributed ingestion orchestration: there is exactly one owner and no work sharing.
 */
@Slf4j
public class IngestionInstanceLock implements AutoCloseable {

    /** First advisory lock key: "RAG" ingestion namespace. Positive, so it compares as an oid. */
    public static final int LOCK_KEY_NAMESPACE = 0x52414749; // 'RAGI'
    /** Second advisory lock key: the ingestion ownership lock. */
    public static final int LOCK_KEY_INGESTION = 1;

    /** Fence query: is the lock still granted to {@code pid} in this database? */
    static final String HELD_BY_PID_SQL = "SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' "
            + "AND database = (SELECT oid FROM pg_database WHERE datname = current_database()) "
            + "AND classid = " + LOCK_KEY_NAMESPACE + " AND objid = " + LOCK_KEY_INGESTION
            + " AND objsubid = 2 AND granted AND pid = ?";

    private final String url;
    private final String username;
    private final String password;
    private final Duration heartbeatInterval;
    private final List<Runnable> lossListeners = new CopyOnWriteArrayList<>();

    private Connection connection;
    private volatile int backendPid = -1;
    private volatile boolean owned;
    private volatile boolean lost;
    private ScheduledExecutorService heartbeat;

    public IngestionInstanceLock(String url, String username, String password, Duration heartbeatInterval) {
        if (heartbeatInterval == null || heartbeatInterval.isNegative() || heartbeatInterval.isZero()) {
            throw new IllegalArgumentException("rag.ingestion.instance-lock.heartbeat-interval must be positive");
        }
        this.url = url;
        this.username = username;
        this.password = password;
        this.heartbeatInterval = heartbeatInterval;
    }

    /**
     * Opens the lock session and takes the lock, or fails closed. Idempotent while owned.
     *
     * @throws IngestionOwnershipException when another instance owns ingestion of this database, or the
     *                                     lock could not be taken
     */
    public synchronized void acquire() {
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
            connection = c;
            backendPid = pid;
            owned = true;
            startHeartbeat();
            log.info("Acquired the single-instance ingestion lock (session pid {})", pid);
        } catch (SQLException e) {
            closeQuietly(c);
            throw new IngestionOwnershipException("the ingestion ownership lock could not be acquired", e);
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

    /** One heartbeat: checks on the lock session itself that it still holds the lock. */
    synchronized void probe() {
        if (!owned) {
            return;
        }
        boolean held;
        try {
            int timeoutSeconds = (int) Math.max(1, heartbeatInterval.toSeconds());
            try (PreparedStatement ps = connection.prepareStatement(HELD_BY_PID_SQL)) {
                ps.setQueryTimeout(timeoutSeconds);
                ps.setInt(1, backendPid);
                try (ResultSet rs = ps.executeQuery()) {
                    held = rs.next() && rs.getLong(1) == 1;
                }
            }
        } catch (SQLException e) {
            held = false;
        }
        if (!held) {
            markLost("the lock session no longer holds the ingestion lock (connection lost or terminated)");
        }
    }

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
        // Listeners (stopping the file route waits for in-flight work) run on their own thread, never
        // while this monitor is held.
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

    /** Registers an action run once when ownership is lost (from the heartbeat thread). */
    public void onLoss(Runnable listener) {
        lossListeners.add(listener);
    }

    /** Whether this instance currently owns ingestion (in-memory view; the fence checks the database). */
    public boolean owned() {
        return owned;
    }

    /** Whether ownership was lost after it had been acquired. */
    public boolean lost() {
        return lost;
    }

    /** The backend pid of the lock session, or -1. */
    public int backendPid() {
        return backendPid;
    }

    /** Fails fast, without a database round trip, when this instance does not own ingestion. */
    public void assertOwned() {
        if (!owned) {
            throw new IngestionOwnershipException(lost
                    ? "ingestion ownership was lost; the write is refused"
                    : "this instance does not own ingestion; the write is refused");
        }
    }

    /**
     * The fence: called inside a store write transaction. Verifies in the database that the lock is still
     * granted to this instance's lock session; otherwise throws, so the transaction rolls back.
     */
    public void verifyInTransaction(JdbcTemplate jdbc) {
        assertOwned();
        Long held = jdbc.queryForObject(HELD_BY_PID_SQL, Long.class, backendPid);
        if (held == null || held != 1L) {
            markLostAsync();
            throw new IngestionOwnershipException("the ingestion lock is no longer held by this instance; the write is refused");
        }
    }

    private void markLostAsync() {
        // Never block a writer on the heartbeat's monitor: record the loss from a short-lived thread.
        Thread t = new Thread(() -> {
            synchronized (this) {
                markLost("the write fence found the lock released");
            }
        }, "ingestion-instance-lock-loss");
        t.setDaemon(true);
        t.start();
    }

    /** Releases the lock and closes the lock session. Ownership ends before the lock is released. */
    @Override
    public synchronized void close() {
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
        }
        if (wasOwned) {
            log.info("Released the single-instance ingestion lock");
        }
    }

    private static void closeQuietly(Connection c) {
        if (c != null) {
            try {
                c.close();
            } catch (SQLException ignored) {
                // closing a broken lock session; the server releases the lock with the session
            }
        }
    }
}
