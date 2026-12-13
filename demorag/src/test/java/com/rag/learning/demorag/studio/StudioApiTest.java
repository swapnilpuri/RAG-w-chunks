package com.rag.learning.demorag.studio;

import com.rag.learning.demorag.access.AccessDirectory;
import com.rag.learning.demorag.access.Role;
import com.rag.learning.demorag.registry.RegistryReader;
import com.rag.learning.demorag.strategy.StrategyRegistry;
import com.rag.learning.demorag.support.HermeticSpringBootTest;
import io.micrometer.core.instrument.MeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.method.HandlerMethod;
import com.rag.learning.demorag.controller.RagExceptionHandler;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.ObjectMapper;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.startsWith;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The Studio catalogue (ADR-0010): strategies, the caller's knowledge bases, the registry list (WF-023) and the
 * ADMIN-only observability summary (WF-026), plus the Studio CORS mapping. Database-free: the access directory
 * and the registry reader are mocks (their SQL is covered by {@code StudioCatalogIT}).
 */
@HermeticSpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "rag.security.enabled=true",
        "rag.security.api-keys=" + StudioApiTest.KEY,
        "rag.security.rate-limit.requests-per-minute=100000",
        "rag.security.daily-call-budget=100000",
        "rag.cors.allowed-origins=http://localhost:4200"})
class StudioApiTest {

    static final String KEY = "studio-api-test-key-0123456789abcdef";
    static final String ORIGIN = "http://localhost:4200";

    @Autowired
    private MockMvc mvc;
    @Autowired
    private StrategyRegistry strategies;
    @Autowired
    private MeterRegistry meters;
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;
    @MockitoBean
    private AccessDirectory directory;
    @MockitoBean
    private RegistryReader registry;

    private final ObjectMapper json = new ObjectMapper();

    @SuppressWarnings("unchecked")
    private Map<String, Object> getJson(String path, int expected) throws Exception {
        String body = mvc.perform(get(path).header("X-API-Key", KEY)).andExpect(status().is(expected))
                .andReturn().getResponse().getContentAsString();
        return json.readValue(body, Map.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void strategiesListsEveryRegisteredVersionInOrder() throws Exception {
        List<Map<String, Object>> items = (List<Map<String, Object>>) getJson("/api/rag/v1/strategies", 200).get("items");
        assertThat(items).extracting(i -> i.get("name")).containsExactly("baseline-dense", "baseline-adjacent");
        for (int i = 0; i < items.size(); i++) {
            StrategyRegistry.Entry entry = strategies.entries().get(i);
            assertThat(items.get(i).get("configId")).isEqualTo(entry.configId());
            assertThat(items.get(i).get("legacyId")).isEqualTo(entry.strategy().legacyId());
            assertThat(items.get(i).get("embeddingProfileId")).isEqualTo(entry.embeddingProfileId());
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void knowledgeBasesAreTheCallersOwnReadableSet() throws Exception {
        when(directory.readableKnowledgeBases(startsWith("apikey:key-"))).thenReturn(List.of("kb-default", "kb-hr"));
        List<Map<String, Object>> items = (List<Map<String, Object>>) getJson("/api/rag/v1/knowledge-bases", 200).get("items");
        assertThat(items).extracting(i -> i.get("id")).containsExactly("kb-default", "kb-hr");
        verify(directory).readableKnowledgeBases(startsWith("apikey:key-"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void registryMapsTheStoredRowsAndParsesTheBody() throws Exception {
        when(registry.list(eq("STRATEGY"), eq(10))).thenReturn(List.of(Map.of(
                "id", "strategy:baseline-dense:e33df434409f537a", "kind", "STRATEGY", "name", "baseline-dense",
                "body", "{\"type\":\"dense\",\"parameters\":{}}", "body_sha256", "e33df434409f537a" + "0".repeat(48),
                "created_at", Timestamp.from(Instant.parse("2026-12-12T00:00:00Z")))));
        Map<String, Object> item = ((List<Map<String, Object>>) getJson("/api/rag/v1/registry?kind=STRATEGY&limit=10", 200)
                .get("items")).getFirst();
        assertThat(item.get("id")).isEqualTo("strategy:baseline-dense:e33df434409f537a");
        assertThat(item.get("createdAt")).isEqualTo("2026-12-12T00:00:00Z");
        assertThat(item.get("body")).isEqualTo(Map.of("type", "dense", "parameters", Map.of()));
    }

    @Test
    void anInvalidRegistryQueryIsRefusedBeforeTheDatabase() throws Exception {
        assertThat(getJson("/api/rag/v1/registry?kind=SECRET", 400).get("errorCode")).isEqualTo("INVALID_REQUEST");
        assertThat(getJson("/api/rag/v1/registry?limit=0", 400).get("errorCode")).isEqualTo("INVALID_REQUEST");
        assertThat(getJson("/api/rag/v1/registry?limit=501", 400).get("errorCode")).isEqualTo("INVALID_REQUEST");
        verifyNoInteractions(registry);
    }

    @Test
    void theObservabilitySummaryRequiresAdmin() throws Exception {
        when(directory.assignedRoles(anyString())).thenReturn(Set.of(Role.READER, Role.KB_EDITOR, Role.EVALUATOR));
        assertThat(getJson("/api/rag/v1/observability/summary", 403).get("errorCode")).isEqualTo("FORBIDDEN");
    }

    @Test
    @SuppressWarnings("unchecked")
    void anAdminReadsOnlyTheRagMeters() throws Exception {
        when(directory.assignedRoles(anyString())).thenReturn(Set.of(Role.ADMIN));
        meters.counter("rag.studio.test.probe").increment();
        List<Map<String, Object>> rows = (List<Map<String, Object>>) getJson("/api/rag/v1/observability/summary", 200)
                .get("meters");
        assertThat(rows).isNotEmpty().allSatisfy(r -> assertThat((String) r.get("name")).startsWith("rag."));
        assertThat(rows).anySatisfy(r -> assertThat(r.get("name")).isEqualTo("rag.studio.test.probe"));
    }

    @Test
    void withoutAKeyTheCatalogueIsUnauthenticated() throws Exception {
        for (String path : List.of("/api/rag/v1/strategies", "/api/rag/v1/knowledge-bases", "/api/rag/v1/registry",
                "/api/rag/v1/observability/summary")) {
            assertThat(mvc.perform(get(path)).andReturn().getResponse().getStatus()).as(path).isEqualTo(401);
        }
        verifyNoInteractions(registry);
        verify(directory, org.mockito.Mockito.never()).readableKnowledgeBases(any());
    }

    @Test
    void theStudioCorsMappingAllowsTheConfiguredOriginWithoutCredentials() throws Exception {
        mvc.perform(options("/api/rag/v1/traces").header("Origin", ORIGIN)
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "x-api-key,traceparent,x-correlation-id"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", ORIGIN))
                .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
        mvc.perform(options("/api/rag/v1/ask/stream").header("Origin", "http://evil.example")
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
        mvc.perform(options("/api/rag/v1/traces").header("Origin", ORIGIN)
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "x-not-a-studio-header"))
                .andExpect(status().isForbidden());
        mvc.perform(options("/api/rag/v1/admin/audit").header("Origin", ORIGIN)
                        .header("Access-Control-Request-Method", "PATCH"))
                .andExpect(status().isForbidden());
        // The accepted /ask contract is unchanged: credentials stay allowed there (RagApiContractTest).
        mvc.perform(options("/api/rag/v1/ask").header("Origin", ORIGIN).header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Credentials", "true"));
    }

    /**
     * Regression guard for G2-F-03: every controller serving {@code /api/rag/v1} is covered by the problem-detail
     * handler, so its errors are problem details and never unhandled exceptions.
     */
    @Test
    void everyApiControllerIsCoveredByTheProblemDetailHandler() {
        Set<Class<?>> covered = Set.of(RagExceptionHandler.class.getAnnotation(RestControllerAdvice.class).assignableTypes());
        Set<String> missing = new TreeSet<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> e : mappings.getHandlerMethods().entrySet()) {
            boolean api = e.getKey().getPatternValues().stream().anyMatch(p -> p.startsWith("/api/rag/v1"));
            if (api && !covered.contains(e.getValue().getBeanType())) {
                missing.add(e.getValue().getBeanType().getSimpleName());
            }
        }
        assertThat(missing).isEmpty();
    }
}
