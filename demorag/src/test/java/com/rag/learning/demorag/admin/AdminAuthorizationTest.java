package com.rag.learning.demorag.admin;

import com.rag.learning.demorag.access.AccessDirectory;
import com.rag.learning.demorag.access.Role;
import com.rag.learning.demorag.audit.AuditEvent;
import com.rag.learning.demorag.audit.AuditLog;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import com.rag.learning.demorag.support.RecordingAuditLog;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * THREAT_MODEL T-17 (ADR-0007 §6): the inventory of admin endpoints is fixed here, so a new one must be added to
 * this test, and every one refuses a principal without the ADMIN role with a 403 FORBIDDEN that is audited as
 * DENIED (T-07), before touching any grant. Database-free: the directory is a mock and the audit log in memory.
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "rag.security.enabled=true",
        "rag.security.api-keys=" + AdminAuthorizationTest.KEY,
        "rag.security.rate-limit.requests-per-minute=100000",
        "rag.security.daily-call-budget=100000"})
class AdminAuthorizationTest {

    static final String KEY = "admin-authz-test-key-0123456789abcdef";

    /** Every admin endpoint: method and pattern. */
    static final Set<String> INVENTORY = Set.of(
            "GET /api/rag/v1/admin/audit",
            "GET /api/rag/v1/admin/principals/{subject}/roles",
            "PUT /api/rag/v1/admin/principals/{subject}/roles/{role}",
            "DELETE /api/rag/v1/admin/principals/{subject}/roles/{role}",
            "PUT /api/rag/v1/admin/knowledge-bases/{kbId}/grants/{subject}/{permission}",
            "DELETE /api/rag/v1/admin/knowledge-bases/{kbId}/grants/{subject}/{permission}",
            "PUT /api/rag/v1/admin/documents/{documentId}/acl/{subject}",
            "DELETE /api/rag/v1/admin/documents/{documentId}/acl/{subject}");

    static final Map<String, String> VALUES = Map.of("{subject}", "apikey:key-0000000b", "{role}", "ADMIN",
            "{kbId}", "kb-hr", "{permission}", "READ", "{documentId}", "doc-1");

    @Autowired
    private MockMvc mvc;
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;
    @Autowired
    private AuditLog audit;
    @MockitoBean
    private AccessDirectory directory;

    static Set<String> adminEndpoints(RequestMappingHandlerMapping mappings) {
        Set<String> endpoints = new TreeSet<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> e : mappings.getHandlerMethods().entrySet()) {
            for (String pattern : e.getKey().getPatternValues()) {
                if (pattern.startsWith("/api/rag/v1/admin")) {
                    e.getKey().getMethodsCondition().getMethods().forEach(m -> endpoints.add(m.name() + " " + pattern));
                }
            }
        }
        return endpoints;
    }

    @Test
    void theAdminEndpointInventoryIsExactlyTheReviewedOne() {
        assertThat(adminEndpoints(mappings)).containsExactlyInAnyOrderElementsOf(INVENTORY);
    }

    @Test
    void everyAdminEndpointRefusesANonAdminAndAuditsTheDenial() throws Exception {
        when(directory.assignedRoles(anyString())).thenReturn(Set.of(Role.READER, Role.KB_EDITOR, Role.EVALUATOR));
        RecordingAuditLog log = (RecordingAuditLog) audit;
        for (String endpoint : INVENTORY) {
            String[] parts = endpoint.split(" ", 2);
            String path = parts[1];
            for (Map.Entry<String, String> v : VALUES.entrySet()) {
                path = path.replace(v.getKey(), v.getValue());
            }
            int before = log.events().size();
            MvcResult result = mvc.perform(request(HttpMethod.valueOf(parts[0]), path).header("X-API-Key", KEY)
                    .header("X-Correlation-Id", "authz-probe")).andReturn();
            assertThat(result.getResponse().getStatus()).as(endpoint).isEqualTo(403);
            assertThat(result.getResponse().getContentAsString()).as(endpoint).contains("\"errorCode\":\"FORBIDDEN\"");
            assertThat(log.events()).as(endpoint).hasSize(before + 1);
            AuditEvent denied = log.events().get(before);
            assertThat(denied.outcome()).isEqualTo(AuditEvent.Outcome.DENIED);
            assertThat(denied.subject()).startsWith("apikey:key-");
            assertThat(denied.correlationId()).isEqualTo("authz-probe");
            assertThat(denied.traceId()).matches("[0-9a-f]{32}");
        }
    }

    @Test
    void withoutAKeyTheAdminApiIsUnauthenticated() throws Exception {
        assertThat(mvc.perform(request(HttpMethod.GET, "/api/rag/v1/admin/audit")).andReturn().getResponse().getStatus())
                .isEqualTo(401);
    }
}
