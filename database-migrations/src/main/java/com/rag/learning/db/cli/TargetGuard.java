package com.rag.learning.db.cli;

import com.rag.learning.db.contract.SchemaContract;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Target identity checks that every mutating migration command passes before it changes anything
 * (M1.1-B; legacy protection ND-3).
 *
 * <p>A database is migrated, adopted or recovered only if ALL of the following hold:
 * <ul>
 *   <li>the operator named it explicitly ({@code --expected-database}) and the connection really is
 *       that database;</li>
 *   <li>it is not a protected name ({@code rag_db}, the historical legacy database name, or a system
 *       database);</li>
 *   <li>a database administrator has bootstrapped it (identity marker present);</li>
 *   <li>the connection is not a superuser and may assume {@code rag_schema_owner} (the migrator);</li>
 *   <li>the server is PostgreSQL 17 or newer.</li>
 * </ul>
 */
public final class TargetGuard {

    /** Facts about the target, for logging (no credentials). */
    public record Target(String database, String user, String serverVersion, String marker, boolean historyPresent,
                         boolean applicationTablesPresent) {
    }

    /** Raised when a guard refuses the target. Nothing has been changed when it is thrown. */
    public static class RefusedException extends Exception {
        public RefusedException(String message) {
            super(message);
        }
    }

    private TargetGuard() {
    }

    public static Target inspect(Connection c) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT current_database(), current_user, current_setting('server_version'), "
                        + "(SELECT shobj_description(oid, 'pg_database') FROM pg_database WHERE datname = current_database()), "
                        + "to_regclass('public." + SchemaContract.HISTORY_TABLE + "') IS NOT NULL, "
                        + "to_regclass('public." + SchemaContract.DOCUMENT_TABLE + "') IS NOT NULL "
                        + "OR to_regclass('public." + SchemaContract.CHUNK_TABLE + "') IS NOT NULL");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            return new Target(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBoolean(5),
                    rs.getBoolean(6));
        }
    }

    public static Target requireMutableTarget(Connection c, String expectedDatabase) throws SQLException, RefusedException {
        if (expectedDatabase == null || expectedDatabase.isBlank()) {
            throw new RefusedException("--expected-database is required for commands that change the database");
        }
        Target t = inspect(c);
        List<String> problems = new ArrayList<>();
        if (!t.database().equals(expectedDatabase)) {
            problems.add("connected to database '" + t.database() + "' but --expected-database is '" + expectedDatabase + "'");
        }
        if (SchemaContract.PROTECTED_DATABASE_NAMES.contains(t.database())) {
            problems.add("database '" + t.database() + "' is protected and is never migrated by this tool "
                    + "(legacy data is assessed only on an authorised, restored copy under a new name)");
        }
        if (!SchemaContract.DATABASE_MARKER.equals(t.marker())) {
            problems.add("database has not been bootstrapped by an administrator (identity marker '"
                    + SchemaContract.DATABASE_MARKER + "' missing)");
        }
        boolean supportedServer;
        try (PreparedStatement ps = c.prepareStatement("SELECT current_setting('server_version_num')::int");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            supportedServer = rs.getInt(1) >= 170000;
        }
        if (!supportedServer) {
            problems.add("PostgreSQL 17 or newer is required, found " + t.serverVersion());
        }
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT r.rolsuper, " + (supportedServer ? "pg_has_role(current_user, ?, 'SET')" : "(?::text IS NULL AND false)") + " "
                        + "FROM pg_roles r WHERE r.rolname = current_user")) {
            ps.setString(1, SchemaContract.ROLE_SCHEMA_OWNER);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                if (rs.getBoolean(1)) {
                    problems.add("connected as a superuser; migrations run as " + SchemaContract.ROLE_MIGRATOR
                            + " (superuser privileges stay with the administrator bootstrap)");
                } else if (supportedServer && !rs.getBoolean(2)) {
                    problems.add("user '" + t.user() + "' cannot assume " + SchemaContract.ROLE_SCHEMA_OWNER);
                }
            }
        } catch (SQLException e) {
            problems.add("role check failed: " + e.getMessage());
        }
        if (!problems.isEmpty()) {
            throw new RefusedException("refused, nothing was changed: " + String.join("; ", problems));
        }
        return t;
    }
}
