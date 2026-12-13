package com.rag.learning.db.it;

import com.rag.learning.core.embedding.EmbeddingProfiles;
import com.rag.learning.core.registry.ContentAddressedId;
import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres.Server;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * V4 and V5 platform tables on a disposable PostgreSQL 17 database (THREAT_MODEL T-05, T-08, T-12, T-16):
 * the registry is immutable and content-addressed, traces, usage and audit are append-only for the query
 * role, the ingestion role reaches only what it needs, the purge function is bounded, and the legacy
 * embedding profile of V4 is exactly the one rag-core computes.
 */
class RegistryGrantsIT {

    private static final String READER = SchemaContract.ROLE_READER;
    private static final String INGEST = SchemaContract.ROLE_INGEST;
    private static final String TRACE_OLD = "0".repeat(31) + "1";
    private static final String TRACE_NEW = "0".repeat(31) + "2";

    private static String db;

    @BeforeAll
    static void migrate() throws Exception {
        DisposablePostgres.require(Server.PG17);
        db = DisposablePostgres.freshMigratedDatabase("v4_grants");
    }

    @AfterAll
    static void drop() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    private static String state(Connection c, String sql) {
        try (Statement s = c.createStatement()) {
            s.execute(sql);
            return "OK";
        } catch (SQLException e) {
            return e.getSQLState();
        }
    }

    private static String one(Connection c, String sql) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            return rs.next() ? rs.getString(1) : null;
        }
    }

    private static String insertConfig(Connection c, ContentAddressedId cfg, String id, String sha) {
        return insertConfig(c, cfg, id, sha, cfg.contentKey());
    }

    private static String insertConfig(Connection c, ContentAddressedId cfg, String id, String sha, long contentKey) {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO rag_config_version (id, kind, name, body, body_sha256, content_key) VALUES (?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, id);
            ps.setString(2, cfg.kind().name());
            ps.setString(3, cfg.name());
            ps.setString(4, cfg.canonicalBody());
            ps.setString(5, sha);
            ps.setLong(6, contentKey);
            ps.executeUpdate();
            return "OK";
        } catch (SQLException e) {
            return e.getSQLState();
        }
    }

    @Test
    void theLegacyProfileOfV4IsTheOneRagCoreComputes() throws Exception {
        ContentAddressedId legacy = EmbeddingProfiles.legacyUnversioned();
        try (Connection c = DisposablePostgres.connect(db, READER)) {
            assertThat(one(c, "SELECT id || '|' || body || '|' || body_sha256 FROM rag_config_version "
                    + "WHERE kind = 'EMBEDDING' AND name = 'legacy-unversioned'"))
                    .isEqualTo(legacy.id() + "|" + legacy.canonicalBody() + "|" + legacy.bodySha256());
            // rag-core's content key is the database's: chunks reference the profile by it (ADR-0005 §6).
            assertThat(one(c, "SELECT content_key FROM rag_config_version WHERE id = '" + legacy.id() + "'"))
                    .isEqualTo(Long.toString(legacy.contentKey()));
            assertThat(one(c, "SELECT ('x' || 'ffffffffffffffff')::bit(64)::bigint || ',' || ('x' || '8000000000000000')::bit(64)::bigint"))
                    .isEqualTo(ContentAddressedId.contentKey("ffffffffffffffff") + "," + ContentAddressedId.contentKey("8000000000000000"));
        }
    }

    @Test
    void theRegistryIsContentAddressedAndImmutable() throws Exception {
        ContentAddressedId cfg = ContentAddressedId.of(ContentAddressedId.Kind.STRATEGY, "grants-probe",
                Map.of("topK", 5, "retriever", "dense"));
        try (Connection c = DisposablePostgres.connect(db, INGEST)) {
            assertThat(insertConfig(c, cfg, cfg.kind().prefix() + ":" + cfg.name() + ":" + "f".repeat(16), cfg.bodySha256()))
                    .as("id must be derived from the body hash").isEqualTo("23514");
            assertThat(insertConfig(c, cfg, cfg.id(), "0".repeat(64))).as("hash must match the body").isEqualTo("23514");
            assertThat(insertConfig(c, cfg, cfg.id(), cfg.bodySha256(), cfg.contentKey() ^ 1L))
                    .as("content key must be the hash prefix").isEqualTo("23514");
            assertThat(insertConfig(c, cfg, cfg.id(), cfg.bodySha256())).isEqualTo("OK");
            assertThat(insertConfig(c, cfg, cfg.id(), cfg.bodySha256())).as("one row per version").isEqualTo("23505");
            assertThat(state(c, "UPDATE rag_config_version SET body = '{}' WHERE id = '" + cfg.id() + "'")).isEqualTo("42501");
            assertThat(state(c, "DELETE FROM rag_config_version WHERE id = '" + cfg.id() + "'")).isEqualTo("42501");
        }
        try (Connection c = DisposablePostgres.connect(db, READER)) {
            assertThat(state(c, "UPDATE rag_config_version SET name = 'x' WHERE id = '" + cfg.id() + "'")).isEqualTo("42501");
            assertThat(state(c, "DELETE FROM rag_config_version")).isEqualTo("42501");
            assertThat(state(c, "TRUNCATE rag_config_version")).isEqualTo("42501");
        }
    }

    @Test
    void tracesAreAppendOnlyAndPurgedOnlyThroughTheBoundedFunction() throws Exception {
        try (Connection c = DisposablePostgres.connect(db, READER)) {
            for (String[] t : new String[][] {{TRACE_OLD, "CURRENT_TIMESTAMP - INTERVAL '2 hours'"}, {TRACE_NEW, "CURRENT_TIMESTAMP"}}) {
                assertThat(state(c, "INSERT INTO rag_trace (trace_id, subject, endpoint, status, capture, started_at, "
                        + "duration_ms, request, response) VALUES ('" + t[0] + "', 'apikey:key-0000000a', 'ask', 'OK', "
                        + "'REDACTED', " + t[1] + ", 5, '{}', '{}')")).isEqualTo("OK");
                assertThat(state(c, "INSERT INTO rag_trace_step (trace_id, step_index, name, started_offset_ms, duration_ms, detail) "
                        + "VALUES ('" + t[0] + "', 0, 'retrieve', 0, 1, '{}')")).isEqualTo("OK");
            }
            assertThat(state(c, "INSERT INTO rag_trace (trace_id, subject, endpoint, status, capture, started_at, duration_ms, "
                    + "request, response) VALUES ('NOT-HEX', 's', 'ask', 'OK', 'REDACTED', now(), 1, '{}', '{}')")).isEqualTo("23514");
            assertThat(state(c, "INSERT INTO rag_trace (trace_id, subject, endpoint, status, capture, started_at, duration_ms, "
                    + "request, response) VALUES ('" + "a".repeat(32) + "', 's', 'ask', 'OK', 'RAW', now(), 1, '{}', '{}')"))
                    .as("capture mode is NONE, REDACTED or FULL").isEqualTo("23514");
            assertThat(state(c, "UPDATE rag_trace SET status = 'X'")).isEqualTo("42501");
            assertThat(state(c, "DELETE FROM rag_trace")).isEqualTo("42501");
            assertThat(state(c, "DELETE FROM rag_trace_step")).isEqualTo("42501");
            // A zero retention is raised to one hour: only the two-hour-old trace (and its step) goes.
            assertThat(one(c, "SELECT rag_purge_traces(INTERVAL '0 seconds')")).isEqualTo("1");
            assertThat(one(c, "SELECT string_agg(trace_id, ',' ORDER BY trace_id) FROM rag_trace")).isEqualTo(TRACE_NEW);
            assertThat(one(c, "SELECT count(*) FROM rag_trace_step")).isEqualTo("1");
        }
        try (Connection c = DisposablePostgres.connect(db, INGEST)) {
            assertThat(state(c, "SELECT rag_purge_traces(INTERVAL '1 day')")).isEqualTo("42501");
            assertThat(state(c, "SELECT * FROM rag_trace")).isEqualTo("42501");
            assertThat(state(c, "SELECT * FROM rag_usage_ledger")).isEqualTo("42501");
            assertThat(state(c, "SELECT * FROM audit_event")).isEqualTo("42501");
            assertThat(state(c, "SELECT * FROM kb_grant")).isEqualTo("42501");
            assertThat(state(c, "SELECT * FROM document_acl")).isEqualTo("42501");
            assertThat(state(c, "SELECT * FROM rag_principal_role")).isEqualTo("42501");
            assertThat(state(c, "SELECT * FROM knowledge_base")).isEqualTo("OK");
        }
    }

    @Test
    void theUsageLedgerIsAppendOnlyAndOnlyAdjustmentsMayBeNegative() throws Exception {
        String model;
        try (Connection c = DisposablePostgres.connect(db, READER)) {
            model = one(c, "SELECT id FROM rag_config_version LIMIT 1");
        }
        String insert = "INSERT INTO rag_usage_ledger (usage_day, subject, model_config_id, call_kind, entry, input_tokens, "
                + "output_tokens, cost, price_version) VALUES (CURRENT_DATE, 'apikey:key-0000000a', '" + model + "', 'GENERATION', ";
        try (Connection c = DisposablePostgres.connect(db, READER)) {
            assertThat(state(c, insert + "'RESERVED', 100, 50, 0.01, 'price:p:0000000000000000')")).isEqualTo("OK");
            assertThat(state(c, insert + "'RESERVED', -1, 0, 0, 'price:p:0000000000000000')")).isEqualTo("23514");
            assertThat(state(c, insert + "'ADJUSTMENT', -40, -10, -0.004, 'price:p:0000000000000000')")).isEqualTo("OK");
            assertThat(state(c, insert + "'REFUND', 1, 1, 0, 'price:p:0000000000000000')")).isEqualTo("23514");
            assertThat(one(c, "SELECT sum(input_tokens) || '|' || sum(cost) FROM rag_usage_ledger")).isEqualTo("60|0.006000");
            assertThat(state(c, "UPDATE rag_usage_ledger SET cost = 0")).isEqualTo("42501");
            assertThat(state(c, "DELETE FROM rag_usage_ledger")).isEqualTo("42501");
        }
    }

    @Test
    void accessTablesValidateSubjectsAndAuditIsAppendOnly() throws Exception {
        try (Connection c = DisposablePostgres.connect(db, READER)) {
            assertThat(state(c, "INSERT INTO kb_grant (kb_id, subject, permission, granted_by) "
                    + "VALUES ('kb-default', 'apikey:key-0000000b', 'READ', 'apikey:key-0000000a')")).isEqualTo("OK");
            assertThat(state(c, "INSERT INTO kb_grant (kb_id, subject, permission, granted_by) "
                    + "VALUES ('kb-default', 'root', 'READ', 'apikey:key-0000000a')")).isEqualTo("23514");
            assertThat(state(c, "INSERT INTO kb_grant (kb_id, subject, permission, granted_by) "
                    + "VALUES ('kb-missing', 'anonymous', 'READ', 'apikey:key-0000000a')")).isEqualTo("23503");
            assertThat(state(c, "INSERT INTO rag_principal_role (subject, role, granted_by) "
                    + "VALUES ('oidc:user-1', 'SUPERUSER', 'apikey:key-0000000a')")).isEqualTo("23514");
            assertThat(state(c, "INSERT INTO rag_principal_role (subject, role, granted_by) "
                    + "VALUES ('oidc:user-1', 'EVALUATOR', 'apikey:key-0000000a')")).isEqualTo("OK");
            assertThat(state(c, "DELETE FROM kb_grant WHERE subject = 'apikey:key-0000000b'")).isEqualTo("OK");
            assertThat(state(c, "UPDATE kb_grant SET permission = 'WRITE'")).isEqualTo("42501");
            assertThat(state(c, "INSERT INTO knowledge_base (id, name, visibility, created_by) "
                    + "VALUES ('kb-x', 'x', 'OPEN', 'anonymous')")).as("knowledge bases are created by migration or M6.1").isEqualTo("42501");
            assertThat(state(c, "INSERT INTO audit_event (subject, action, outcome) "
                    + "VALUES ('apikey:key-0000000a', 'ROLE_GRANT', 'SUCCEEDED')")).isEqualTo("OK");
            assertThat(state(c, "INSERT INTO audit_event (subject, action, outcome) "
                    + "VALUES ('apikey:key-0000000a', 'ROLE_GRANT', 'MAYBE')")).isEqualTo("23514");
            assertThat(state(c, "UPDATE audit_event SET outcome = 'DENIED'")).isEqualTo("42501");
            assertThat(state(c, "DELETE FROM audit_event")).isEqualTo("42501");
            assertThat(one(c, "SELECT count(*) FROM audit_event WHERE id ~ '^[0-9a-f-]{36}$'")).isEqualTo("1");
        }
    }
}
