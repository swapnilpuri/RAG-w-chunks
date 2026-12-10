package com.rag.learning.db.cli;

import com.rag.learning.db.contract.SchemaContract;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

/**
 * Concurrency boundaries of the mutating migration commands (REV-B1-01).
 *
 * <ul>
 *   <li><b>Operation lock.</b> {@code migrate}, {@code adopt} and {@code recover-v2} hold a session-level
 *       advisory lock on a dedicated guard connection for their whole run. A second operation on the same
 *       database is refused, not queued. The key differs from Flyway's own lock, which still serialises
 *       Flyway internally.</li>
 *   <li><b>Adoption maintenance mode.</b> {@code adopt} revokes CONNECT on the database from the runtime
 *       roles ({@code rag_ingest}, {@code rag_reader}) as the database owner, so the services cannot open
 *       new connections, and refuses while any other client session is connected to the database. The
 *       revocation is undone when adoption ends, whatever the outcome.</li>
 * </ul>
 * Write-blocking table locks for the verification-to-baseline interval are taken by {@code adopt} itself
 * (see {@link RagDbCli}). Database administrators (superusers) cannot be locked out by a non-superuser
 * tool; their sessions are detected and refused or reported, and the runbook requires them to stay off.
 */
public final class OperationBoundary implements AutoCloseable {

    /** Advisory lock key of the migration operations ("RAGMIGR1"). */
    public static final long OPERATION_LOCK_KEY = 0x5241474D49475231L;

    private static final List<String> RUNTIME_ROLES = List.of(SchemaContract.ROLE_INGEST, SchemaContract.ROLE_READER);

    private final Connection guard;
    private final List<String> revokedConnect = new ArrayList<>();
    private boolean locked;

    private OperationBoundary(Connection guard) {
        this.guard = guard;
    }

    /** Takes the operation lock on the (autocommit) guard connection, or refuses. */
    static OperationBoundary acquire(Connection guard) throws SQLException, TargetGuard.RefusedException {
        OperationBoundary boundary = new OperationBoundary(guard);
        try (PreparedStatement ps = guard.prepareStatement("SELECT pg_try_advisory_lock(?)")) {
            ps.setLong(1, OPERATION_LOCK_KEY);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                boundary.locked = rs.getBoolean(1);
            }
        }
        if (!boundary.locked) {
            throw new TargetGuard.RefusedException("another migration operation (migrate, adopt or recover-v2) is "
                    + "running on this database; nothing was changed");
        }
        return boundary;
    }

    /**
     * Enters adoption maintenance mode: the runtime roles lose CONNECT (committed at once, so it applies
     * to new connections immediately). Only roles that had CONNECT are revoked and later re-granted.
     */
    void enterMaintenance() throws SQLException, TargetGuard.RefusedException {
        String database = database();
        for (String role : RUNTIME_ROLES) {
            if (roleExists(role) && hasConnect(role, database)) {
                asOwner("REVOKE CONNECT ON DATABASE " + quoteIdent(database) + " FROM " + role);
                revokedConnect.add(role);
                if (hasConnect(role, database)) {
                    throw new TargetGuard.RefusedException("role " + role + " can still connect to '" + database
                            + "' after CONNECT was revoked (granted through PUBLIC or a membership); run the "
                            + "bootstrap first. Nothing was changed.");
                }
            }
        }
    }

    /** Client sessions connected to this database other than the guard connection itself. */
    List<String> foreignSessions() throws SQLException {
        List<String> sessions = new ArrayList<>();
        // Other roles' rows show pid, datid, usename and application_name to every role; background
        // workers (autovacuum and the like) have no user name.
        try (PreparedStatement ps = guard.prepareStatement(
                "SELECT pid, usename, coalesce(application_name, '') FROM pg_stat_activity "
                        + "WHERE datid = (SELECT oid FROM pg_database WHERE datname = current_database()) "
                        + "AND pid <> pg_backend_pid() AND usename IS NOT NULL ORDER BY pid");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                sessions.add("pid " + rs.getInt(1) + " user " + rs.getString(2)
                        + (rs.getString(3).isEmpty() ? "" : " application '" + rs.getString(3) + "'"));
            }
        }
        return sessions;
    }

    /** Restores CONNECT and releases the operation lock. Never throws on a closed guard connection. */
    @Override
    public void close() throws SQLException {
        SQLException failure = null;
        try {
            if (!guard.isClosed()) {
                if (!guard.getAutoCommit()) {
                    guard.rollback();
                    guard.setAutoCommit(true);
                }
                String database = database();
                for (String role : revokedConnect) {
                    asOwner("GRANT CONNECT ON DATABASE " + quoteIdent(database) + " TO " + role);
                }
                revokedConnect.clear();
                if (locked) {
                    try (PreparedStatement ps = guard.prepareStatement("SELECT pg_advisory_unlock(?)")) {
                        ps.setLong(1, OPERATION_LOCK_KEY);
                        ps.executeQuery().close();
                    }
                    locked = false;
                }
            }
        } catch (SQLException e) {
            failure = e;
        }
        if (failure != null) {
            throw failure;
        }
    }

    List<String> revokedRoles() {
        return List.copyOf(revokedConnect);
    }

    private String database() throws SQLException {
        try (Statement s = guard.createStatement(); ResultSet rs = s.executeQuery("SELECT current_database()")) {
            rs.next();
            return rs.getString(1);
        }
    }

    private boolean roleExists(String role) throws SQLException {
        try (PreparedStatement ps = guard.prepareStatement("SELECT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = ?)")) {
            ps.setString(1, role);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }

    private boolean hasConnect(String role, String database) throws SQLException {
        try (PreparedStatement ps = guard.prepareStatement("SELECT has_database_privilege(?, ?, 'CONNECT')")) {
            ps.setString(1, role);
            ps.setString(2, database);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getBoolean(1);
            }
        }
    }

    private void asOwner(String sql) throws SQLException {
        try (Statement s = guard.createStatement()) {
            s.execute("SET ROLE " + SchemaContract.ROLE_SCHEMA_OWNER);
            try {
                s.execute(sql);
            } finally {
                s.execute("RESET ROLE");
            }
        }
    }

    static String quoteIdent(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }
}
