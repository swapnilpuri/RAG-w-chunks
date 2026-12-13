package com.rag.learning.demorag.it;

import com.rag.learning.db.contract.SchemaContract;
import com.rag.learning.db.it.DisposablePostgres;
import com.rag.learning.db.it.DisposablePostgres.Server;
import com.rag.learning.demorag.access.AccessScopeResolver;
import com.rag.learning.demorag.audit.AuditLog;
import com.rag.learning.demorag.audit.JdbcAuditLog;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * THREAT_MODEL T-07 and T-18 (ADR-0007 §6, NFR-AUD-001) against a disposable, migrated PostgreSQL 17 database read
 * by rag_reader. Every role, grant and document-ACL change, every refused admin call and every failed change is
 * an audit entry with the actor, the target and the request's correlation and trace ids. A change applies to the
 * very next request (roles and grants are read per request, no cache), and the query role can neither change
 * nor remove an audit entry.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
class AdminAuditIT {

    static final String KEY_ADMIN = "admin-audit-it-key-admin-0123456789abcdef";
    static final String KEY_ALICE = "admin-audit-it-key-alice-0123456789abcdef";
    static final String KEY_BOB = "admin-audit-it-key-bob-0123456789abcdef";
    private static String database;

    @DynamicPropertySource
    static void disposableDatabase(DynamicPropertyRegistry registry) throws Exception {
        DisposablePostgres.require(Server.PG17);
        database = DisposablePostgres.freshMigratedDatabase("admin_audit");
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement()) {
            s.execute("INSERT INTO knowledge_base (id, name, visibility, created_by) VALUES "
                    + "('kb-hr', 'HR', 'RESTRICTED', 'migration:test')");
            s.execute("INSERT INTO document_master (id, filename, file_type, total_chunks, status, kb_id) "
                    + "VALUES ('hr-doc', 'hr.md', 'md', 0, 'READY', 'kb-hr')");
        }
        registry.add("spring.datasource.url", () -> DisposablePostgres.url(Server.PG17, database));
        registry.add("spring.datasource.username", () -> SchemaContract.ROLE_READER);
        registry.add("spring.datasource.password", () -> DisposablePostgres.rolePassword(SchemaContract.ROLE_READER));
        registry.add("rag.database.schema-validation.enabled", () -> "true");
        registry.add("rag.security.enabled", () -> "true");
        registry.add("rag.security.api-keys", () -> KEY_ADMIN + "," + KEY_ALICE + "," + KEY_BOB);
        registry.add("rag.security.rate-limit.requests-per-minute", () -> "1000");
        registry.add("rag.security.daily-call-budget", () -> "1000");
        registry.add("rag.access.bootstrap-admins", () -> TraceAccessIT.subject(KEY_ADMIN));
    }

    @AfterAll
    static void dropDatabases() throws Exception {
        DisposablePostgres.dropCreatedDatabases();
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper json;
    @Autowired
    private AccessScopeResolver scopes;
    @Autowired
    private AuditLog audit;

    private MvcResult call(String method, String path, String key, String correlationId) throws Exception {
        return mvc.perform(request(HttpMethod.valueOf(method), path).header("X-API-Key", key)
                .header("X-Correlation-Id", correlationId)).andReturn();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> body(MvcResult result) throws Exception {
        return json.readValue(result.getResponse().getContentAsString(), Map.class);
    }

    /** The audit row with this correlation id (exactly one). */
    private Map<String, Object> auditRow(String correlationId) throws SQLException {
        try (Connection c = DisposablePostgres.admin(Server.PG17, database); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT subject, action, target, outcome, trace_id, details::text "
                     + "FROM audit_event WHERE correlation_id = '" + correlationId + "'")) {
            assertThat(rs.next()).as("an audit entry for " + correlationId).isTrue();
            Map<String, Object> row = Map.of("subject", rs.getString(1), "action", rs.getString(2),
                    "target", rs.getString(3), "outcome", rs.getString(4), "traceId", rs.getString(5),
                    "details", rs.getString(6));
            assertThat(rs.next()).as("exactly one entry for " + correlationId).isFalse();
            return row;
        }
    }

    @Test
    void grantsApplyToTheNextRequestAndEveryChangeIsAudited() throws Exception {
        String admin = TraceAccessIT.subject(KEY_ADMIN);
        String alice = TraceAccessIT.subject(KEY_ALICE);
        assertThat(scopes.resolve(alice, List.of()).knowledgeBaseIds()).doesNotContain("kb-hr");

        MvcResult granted = call("PUT", "/api/rag/v1/admin/knowledge-bases/kb-hr/grants/" + alice + "/READ", KEY_ADMIN, "it-grant-1");
        assertThat(granted.getResponse().getStatus()).isEqualTo(200);
        assertThat(body(granted)).containsEntry("changed", true).containsEntry("action", "KB_GRANT_ADDED");
        assertThat(scopes.resolve(alice, List.of()).knowledgeBaseIds()).as("effective immediately").contains("kb-hr");
        Map<String, Object> row = auditRow("it-grant-1");
        assertThat(row).containsEntry("subject", admin).containsEntry("action", "KB_GRANT_ADDED")
                .containsEntry("outcome", "SUCCEEDED").containsEntry("target", "kb:kb-hr/subject:" + alice + "/permission:READ");
        assertThat((String) row.get("traceId")).matches("[0-9a-f]{32}")
                .isEqualTo(granted.getResponse().getHeader("X-Trace-Id"));

        assertThat(body(call("PUT", "/api/rag/v1/admin/knowledge-bases/kb-hr/grants/" + alice + "/READ", KEY_ADMIN, "it-grant-2")))
                .as("idempotent").containsEntry("changed", false);
        assertThat(auditRow("it-grant-2").get("details").toString()).contains("\"changed\": false");

        assertThat(call("DELETE", "/api/rag/v1/admin/knowledge-bases/kb-hr/grants/" + alice + "/READ", KEY_ADMIN, "it-revoke-1")
                .getResponse().getStatus()).isEqualTo(200);
        assertThat(scopes.resolve(alice, List.of()).knowledgeBaseIds()).as("revoked for the next request").doesNotContain("kb-hr");
        assertThat(auditRow("it-revoke-1")).containsEntry("action", "KB_GRANT_REMOVED").containsEntry("outcome", "SUCCEEDED");
    }

    @Test
    void aRoleChangeIsEffectiveOnTheNextRequestWithoutACache() throws Exception {
        String bob = TraceAccessIT.subject(KEY_BOB);
        assertThat(call("GET", "/api/rag/v1/admin/audit", KEY_BOB, "it-bob-1").getResponse().getStatus()).isEqualTo(403);
        assertThat(auditRow("it-bob-1")).containsEntry("subject", bob).containsEntry("outcome", "DENIED")
                .containsEntry("action", "AUDIT_READ");

        assertThat(call("PUT", "/api/rag/v1/admin/principals/" + bob + "/roles/ADMIN", KEY_ADMIN, "it-role-1")
                .getResponse().getStatus()).isEqualTo(200);
        assertThat(auditRow("it-role-1")).containsEntry("action", "ROLE_GRANTED").containsEntry("outcome", "SUCCEEDED");
        MvcResult asAdmin = call("GET", "/api/rag/v1/admin/audit?limit=100", KEY_BOB, "it-bob-2");
        assertThat(asAdmin.getResponse().getStatus()).as("granted for the next request").isEqualTo(200);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> items = (List<Map<String, Object>>) body(asAdmin).get("items");
        assertThat(items).extracting(i -> i.get("correlationId")).contains("it-role-1", "it-bob-1");

        assertThat(call("DELETE", "/api/rag/v1/admin/principals/" + bob + "/roles/ADMIN", KEY_ADMIN, "it-role-2")
                .getResponse().getStatus()).isEqualTo(200);
        assertThat(call("GET", "/api/rag/v1/admin/audit", KEY_BOB, "it-bob-3").getResponse().getStatus())
                .as("revoked for the next request (T-18)").isEqualTo(403);
        assertThat(auditRow("it-bob-3")).containsEntry("outcome", "DENIED");
    }

    @Test
    void documentAclChangesAndFailedChangesAreAudited() throws Exception {
        String bob = TraceAccessIT.subject(KEY_BOB);
        assertThat(body(call("PUT", "/api/rag/v1/admin/documents/hr-doc/acl/" + bob, KEY_ADMIN, "it-acl-1")))
                .containsEntry("changed", true);
        assertThat(auditRow("it-acl-1")).containsEntry("action", "DOCUMENT_ACL_ADDED");
        assertThat(body(call("DELETE", "/api/rag/v1/admin/documents/hr-doc/acl/" + bob, KEY_ADMIN, "it-acl-2")))
                .containsEntry("changed", true);

        MvcResult missing = call("PUT", "/api/rag/v1/admin/knowledge-bases/kb-missing/grants/" + bob + "/READ", KEY_ADMIN, "it-fail-1");
        assertThat(missing.getResponse().getStatus()).isEqualTo(404);
        assertThat(auditRow("it-fail-1")).containsEntry("outcome", "FAILED").containsEntry("action", "KB_GRANT_ADDED");
        assertThat(call("PUT", "/api/rag/v1/admin/documents/no-such-doc/acl/" + bob, KEY_ADMIN, "it-fail-2")
                .getResponse().getStatus()).isEqualTo(404);
        assertThat(call("PUT", "/api/rag/v1/admin/principals/" + bob + "/roles/SUPERUSER", KEY_ADMIN, "it-bad-1")
                .getResponse().getStatus()).isEqualTo(400);
        assertThat(call("PUT", "/api/rag/v1/admin/principals/not-a-subject/roles/ADMIN", KEY_ADMIN, "it-bad-2")
                .getResponse().getStatus()).isEqualTo(400);
    }

    @Test
    void theQueryRoleCanNeitherChangeNorRemoveAnAuditEntry() throws Exception {
        call("GET", "/api/rag/v1/admin/audit", KEY_ALICE, "it-append-only");
        assertThat(auditRow("it-append-only")).containsEntry("outcome", "DENIED");
        try (Connection c = DisposablePostgres.connect(database, SchemaContract.ROLE_READER); Statement s = c.createStatement()) {
            assertThatThrownBy(() -> s.executeUpdate("UPDATE audit_event SET outcome = 'SUCCEEDED' WHERE correlation_id = 'it-append-only'"))
                    .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("42501"));
            assertThatThrownBy(() -> s.executeUpdate("DELETE FROM audit_event WHERE correlation_id = 'it-append-only'"))
                    .isInstanceOfSatisfying(SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("42501"));
        }
        assertThat(audit).as("database tests keep the JDBC audit log").isInstanceOf(JdbcAuditLog.class);
    }
}
