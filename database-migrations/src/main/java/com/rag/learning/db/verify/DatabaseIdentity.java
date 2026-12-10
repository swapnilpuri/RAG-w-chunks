package com.rag.learning.db.verify;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

/**
 * Physical identity of the database behind a JDBC connection (REV-B1-02).
 *
 * <p>A JDBC URL is only a representation: different URLs (default or explicit port, extra parameters,
 * multi-host lists, another user) can reach the same physical database. Identity is therefore taken
 * from the server, never from the URL:
 * <ul>
 *   <li>the cluster's {@code system_identifier} ({@code pg_control_system()}, unique per {@code initdb};
 *       a physical clone of a cluster shares it), and</li>
 *   <li>the database OID within that cluster.</li>
 * </ul>
 * Whether two connections reach the same cluster is decided by a live probe as well: the source
 * connection tags itself with a random {@code application_name}, and the other connection looks for
 * that tag in {@code pg_stat_activity}, which shows every session of its own cluster (the database OID
 * and application name are visible to every role). If the tag is visible, both connections are on one
 * cluster, and they reach the same physical database exactly when the database OIDs are equal.
 * Requires direct connections to PostgreSQL (no transaction-pooling proxy in between).
 */
public record DatabaseIdentity(String database, long databaseOid, String systemIdentifier, String serverVersion) {

    /** The relation between a source and a candidate restored database. */
    public record Comparison(DatabaseIdentity source, DatabaseIdentity restored, boolean sameCluster) {

        /** True when both connections reach the very same physical database. */
        public boolean samePhysicalDatabase() {
            return sameCluster && source.databaseOid() == restored.databaseOid();
        }
    }

    private static final String IDENTITY_SQL = "SELECT current_database(), "
            + "(SELECT oid FROM pg_database WHERE datname = current_database()), "
            + "current_setting('server_version')";

    public static DatabaseIdentity of(Connection connection) throws SQLException {
        String database;
        long oid;
        String version;
        try (PreparedStatement ps = connection.prepareStatement(IDENTITY_SQL); ResultSet rs = ps.executeQuery()) {
            rs.next();
            database = rs.getString(1);
            oid = rs.getLong(2);
            version = rs.getString(3);
        }
        return new DatabaseIdentity(database, oid, systemIdentifier(connection), version);
    }

    /** The cluster's system identifier, or {@code null} where the role may not read pg_control_system(). */
    static String systemIdentifier(Connection connection) throws SQLException {
        boolean autoCommit = connection.getAutoCommit();
        java.sql.Savepoint savepoint = autoCommit ? null : connection.setSavepoint();
        try (PreparedStatement ps = connection.prepareStatement("SELECT system_identifier::text FROM pg_control_system()");
             ResultSet rs = ps.executeQuery()) {
            return rs.next() ? rs.getString(1) : null;
        } catch (SQLException e) {
            if ("42501".equals(e.getSQLState())) { // insufficient privilege: identity rests on the live probe
                if (savepoint != null) {
                    connection.rollback(savepoint);
                }
                return null;
            }
            throw e;
        } finally {
            if (savepoint != null) {
                try {
                    connection.releaseSavepoint(savepoint);
                } catch (SQLException ignored) {
                    // already rolled back
                }
            }
        }
    }

    /**
     * Compares the identities of two open connections, including the live same-cluster probe. The
     * source connection's application name is restored afterwards.
     */
    public static Comparison compare(Connection source, Connection restored) throws SQLException {
        DatabaseIdentity s = of(source);
        DatabaseIdentity r = of(restored);
        String tag = "rag-identity-probe-" + UUID.randomUUID();
        String previous;
        try (PreparedStatement ps = source.prepareStatement("SELECT current_setting('application_name')");
             ResultSet rs = ps.executeQuery()) {
            rs.next();
            previous = rs.getString(1);
        }
        setApplicationName(source, tag);
        boolean sameCluster;
        try (PreparedStatement ps = restored.prepareStatement(
                "SELECT EXISTS (SELECT 1 FROM pg_stat_activity WHERE application_name = ?)")) {
            ps.setString(1, tag);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                sameCluster = rs.getBoolean(1);
            }
        } finally {
            setApplicationName(source, previous);
        }
        if (!sameCluster && s.systemIdentifier() != null && s.systemIdentifier().equals(r.systemIdentifier())
                && s.databaseOid() == r.databaseOid()) {
            // A physical clone (same system identifier and OID, different server): treat as the same
            // database, because a backup restored with pg_restore never has this shape.
            sameCluster = true;
        }
        return new Comparison(s, r, sameCluster);
    }

    private static void setApplicationName(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT set_config('application_name', ?, false)")) {
            ps.setString(1, name);
            ps.executeQuery().close();
        }
    }
}
