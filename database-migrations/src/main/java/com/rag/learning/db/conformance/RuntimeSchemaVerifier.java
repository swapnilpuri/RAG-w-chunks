package com.rag.learning.db.conformance;

import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.conformance.ConformanceIssue.Code;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Startup schema readiness verification for the services (M1.1-B HD-04, M1.1-C DEF-004).
 *
 * <p>The services never migrate. Before normal operation they verify, read-only and without Flyway:
 * the full catalog conformance at this build's latest migration (including the stored embedding
 * dimension and the migration history against the build's manifest), and that they run with a
 * least-privilege runtime role. Any incompatibility fails startup with a classified report.
 *
 * <p>One deliberate exception: a missing or not-yet-valid ANN index (for example after the documented
 * manual index rollback, or while an interrupted concurrent build awaits recovery) does not stop the
 * service. It is reported as {@link Result#annIndexAvailable()} {@code false}, and retrieval then uses
 * the exact search path or refuses, as configured. An ANN index with a different definition is never
 * tolerated.
 */
public final class RuntimeSchemaVerifier {

    /** The access a service requires. */
    public enum Access {
        /**
         * Retrieval: SELECT only on the document tables, no access to ingestion jobs; on the V4/V5 platform
         * tables exactly the privileges of {@code rag_reader} in the platform contract (append-only traces,
         * usage and audit; grant management). Any other privilege is rejected (least privilege).
         */
        READ_ONLY,
        /**
         * Ingestion: SELECT, INSERT, UPDATE, DELETE on the two application tables and SELECT, INSERT, UPDATE
         * (no DELETE) on the V3 ingestion job table; on the V4/V5 platform tables exactly the privileges of
         * {@code rag_ingest} in the platform contract (registering configurations, reading knowledge bases).
         */
        READ_WRITE
    }

    /** Verification outcome for a schema that is ready. */
    public record Result(ConformanceReport report, boolean annIndexAvailable, String runtimeRole) {
    }

    /** Thrown when the schema or the runtime role is not ready; carries the classified report. */
    public static class SchemaNotReadyException extends RuntimeException {
        private final transient ConformanceReport report;

        public SchemaNotReadyException(String message, ConformanceReport report) {
            super(message);
            this.report = report;
        }

        public ConformanceReport report() {
            return report;
        }
    }

    private RuntimeSchemaVerifier() {
    }

    public static Result verify(Connection connection, Access access) throws SQLException {
        ConformanceReport full = SchemaConformanceChecker.check(connection, ConformanceMode.FULL);
        List<ConformanceIssue> blocking = new ArrayList<>();
        boolean annAvailable = true;
        String annObject = "index " + SchemaContract.CHUNK_TABLE + "." + SchemaContract.ANN_INDEX;
        for (ConformanceIssue issue : full.issues()) {
            if (issue.object().equals(annObject)
                    && (issue.code() == Code.INDEX_MISSING || issue.code() == Code.INDEX_INVALID)) {
                annAvailable = false;
            } else {
                blocking.add(issue);
            }
        }
        String role = leastPrivilegeIssues(connection, access, blocking);
        Map<String, String> facts = new LinkedHashMap<>(full.facts());
        facts.put("runtime_access", access.name());
        facts.put("ann_index_available", String.valueOf(annAvailable));
        ConformanceReport report = new ConformanceReport(ConformanceMode.FULL, Map.copyOf(facts), List.copyOf(blocking));
        if (!blocking.isEmpty()) {
            throw new SchemaNotReadyException("Database schema is not ready for this service ("
                    + report.issueCodes() + "). The services never migrate: apply the migrations with the "
                    + "database-migrations command line, or fix the reported incompatibility.\n" + report.describe(), report);
        }
        return new Result(report, annAvailable, role);
    }

    private static String leastPrivilegeIssues(Connection connection, Access access, List<ConformanceIssue> out)
            throws SQLException {
        String role;
        boolean superuser;
        boolean ownerMember;
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT current_user, r.rolsuper, "
                        + "pg_has_role(current_user, 'rag_schema_owner', 'MEMBER') "
                        + "OR pg_has_role(current_user, 'rag_migrator', 'MEMBER') "
                        + "FROM pg_roles r WHERE r.rolname = current_user")) {
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                role = rs.getString(1);
                superuser = rs.getBoolean(2);
                ownerMember = rs.getBoolean(3);
            }
        }
        if (superuser || ownerMember) {
            out.add(new ConformanceIssue(Code.RUNTIME_ROLE_NOT_LEAST_PRIVILEGE, "runtime role " + role,
                    "a runtime role (" + SchemaContract.ROLE_INGEST + " or " + SchemaContract.ROLE_READER
                            + "), neither superuser nor schema owner nor migrator",
                    superuser ? "superuser" : "member of the schema owner or migrator role"));
            return role;
        }
        List<String> tables = new ArrayList<>(List.of(SchemaContract.DOCUMENT_TABLE, SchemaContract.CHUNK_TABLE, SchemaContract.JOB_TABLE));
        tables.addAll(PlatformSchema.TABLES);
        String contractRole = access == Access.READ_WRITE ? SchemaContract.ROLE_INGEST : SchemaContract.ROLE_READER;
        for (String table : tables) {
            try (PreparedStatement ps = connection.prepareStatement("SELECT to_regclass(?) IS NOT NULL")) {
                ps.setString(1, "public." + table);
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    if (!rs.getBoolean(1)) {
                        continue; // already reported as TABLE_MISSING by the conformance check
                    }
                }
            }
            for (String privilege : List.of("SELECT", "INSERT", "UPDATE", "DELETE", "TRUNCATE")) {
                boolean has;
                try (PreparedStatement ps = connection.prepareStatement(
                        "SELECT has_table_privilege(current_user, ?, ?)")) {
                    ps.setString(1, "public." + table);
                    ps.setString(2, privilege);
                    try (ResultSet rs = ps.executeQuery()) {
                        rs.next();
                        has = rs.getBoolean(1);
                    }
                }
                boolean want = PlatformSchema.PRIVILEGES.containsKey(table)
                        ? PlatformSchema.PRIVILEGES.get(table).getOrDefault(contractRole, java.util.Set.of()).contains(privilege)
                        : table.equals(SchemaContract.JOB_TABLE)
                        // V3 job records: ingestion reads, inserts and updates them (no DELETE: audit trail);
                        // retrieval has no access at all.
                        ? access == Access.READ_WRITE && !privilege.equals("TRUNCATE") && !privilege.equals("DELETE")
                        : privilege.equals("SELECT") || (access == Access.READ_WRITE && !privilege.equals("TRUNCATE"));
                if (has != want) {
                    out.add(new ConformanceIssue(want ? Code.PRIVILEGE_MISSING : Code.RUNTIME_ROLE_NOT_LEAST_PRIVILEGE,
                            "runtime role " + role + " on " + table,
                            (want ? "" : "no ") + privilege + " for " + access, has ? "granted" : "not granted"));
                }
            }
        }
        return role;
    }
}
