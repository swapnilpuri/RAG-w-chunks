package com.rag.learning.demorag.security;

import com.rag.learning.demorag.support.HermeticSpringBootTest;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * SEC-010: allowed CORS origins come from configuration per profile. The default (and dev) profile allows the
 * Angular dev server (RagApiContractTest keeps that contract); a deployment profile that lists its own origin
 * allows only that origin, and an empty list disables cross-origin access. Preflights need no API key.
 */
class CorsConfiguredOriginsTest {

    /**
     * A browser grants cross-origin access only when the response carries Access-Control-Allow-Origin, so a
     * refusal is asserted as the absence of that header. Where a CORS mapping exists Spring also answers 403;
     * with no mapping at all the preflight is not CORS-processed (200 without any CORS header).
     */
    static org.springframework.test.web.servlet.ResultActions preflight(MockMvc mvc, String origin, boolean allowed)
            throws Exception {
        var result = mvc.perform(options("/api/rag/v1/ask")
                .header("Origin", origin)
                .header("Access-Control-Request-Method", "POST"));
        if (allowed) {
            result.andExpect(status().isOk()).andExpect(header().string("Access-Control-Allow-Origin", origin));
        } else {
            result.andExpect(header().doesNotExist("Access-Control-Allow-Origin"))
                    .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
        }
        return result;
    }

    @Nested
    @HermeticSpringBootTest
    @AutoConfigureMockMvc
    @TestPropertySource(properties = {"rag.cors.allowed-origins=https://rag.example.org", "rag.security.enabled=true",
            "rag.security.api-keys=cors-test-key-0123456789-abcdef"})
    class DeploymentProfileWithItsOwnOrigin {

        @Autowired
        MockMvc mvc;

        @Test
        void onlyTheConfiguredOriginIsAllowed() throws Exception {
            preflight(mvc, "https://rag.example.org", true);
            preflight(mvc, "http://localhost:4200", false).andExpect(status().isForbidden());
            preflight(mvc, "http://evil.example", false).andExpect(status().isForbidden());
        }
    }

    @Nested
    @HermeticSpringBootTest
    @AutoConfigureMockMvc
    @TestPropertySource(properties = "rag.cors.allowed-origins=")
    class ProfileWithoutCrossOriginAccess {

        @Autowired
        MockMvc mvc;

        @Test
        void noOriginIsAllowed() throws Exception {
            preflight(mvc, "http://localhost:4200", false);
        }
    }
}
