package com.sahildas.workflow.workflowservice.api;

import com.sahildas.workflow.workflowservice.support.IntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@IntegrationTest
@TestPropertySource(properties = "platform.security.enabled=true")
@Import(SecurityIT.NoRealIssuer.class)
class SecurityIT {

    @Autowired
    MockMvc mvc;

    @Test
    void healthAndDocsStayPublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/api-docs")).andExpect(status().isOk());
    }

    @Test
    void apiRequiresAToken() throws Exception {
        mvc.perform(get("/api/v1/workflows")).andExpect(status().isUnauthorized());
    }

    @Test
    void scopesAreEnforced() throws Exception {
        mvc.perform(get("/api/v1/workflows").with(jwt().authorities(() -> "SCOPE_workflows:read")))
                .andExpect(status().isOk());

        mvc.perform(post("/api/v1/workflows").with(jwt().authorities(() -> "SCOPE_workflows:read"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"nope\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(get("/actuator/prometheus").with(jwt().authorities(() -> "SCOPE_workflows:read")))
                .andExpect(status().isForbidden());
    }

    @Test
    void creatorIsTakenFromTheToken() throws Exception {
        mvc.perform(post("/api/v1/workflows")
                        .with(jwt().jwt(j -> j.claim("preferred_username", "alice"))
                                .authorities(() -> "SCOPE_workflows:write"))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Secured " + System.nanoTime() + "\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.createdBy").value("alice"));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class NoRealIssuer {
        @Bean
        JwtDecoder jwtDecoder() {
            return token -> {
                throw new JwtException("tests use the jwt() request post-processor");
            };
        }
    }
}
