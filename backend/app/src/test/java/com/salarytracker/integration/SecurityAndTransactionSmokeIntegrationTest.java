package com.salarytracker.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class SecurityAndTransactionSmokeIntegrationTest extends MySqlIntegrationTestSupport {
    private static final String TEST_SECRET = "smoke-test-secret-key-must-be-at-least-32-bytes-long";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        registry.add("app.jwt.secret", () -> TEST_SECRET);
        registry.add("app.security.secret-key", () -> TEST_SECRET);
        registry.add("app.security.strict-secrets", () -> "true");
        registry.add("app.auth.registration-enabled", () -> "true");
        registry.add("app.auth.rate-limit-enabled", () -> "false");
        registry.add("app.docs.public-enabled", () -> "false");
        registry.add("springdoc.api-docs.enabled", () -> "false");
        registry.add("springdoc.swagger-ui.enabled", () -> "false");
        registry.add("app.mcp.oauth-enabled", () -> "false");
    }

    @Test
    void verifiesCoreSecurityHeadersAuthEtagAndErrorBoundaries() throws Exception {
        mockMvc.perform(get("/api/health"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/tasks"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/swagger-ui.html"))
                .andExpect(status().isUnauthorized());

        String username = "smoke_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String password = "SmokePass!2027";
        MvcResult registerResult = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "username", username,
                                "password", password,
                                "nickname", "冒烟测试用户"))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode registerJson = objectMapper.readTree(registerResult.getResponse().getContentAsString());
        String token = registerJson.path("data").path("accessToken").asText();
        assertNotNull(token);
        assertFalse(token.isBlank());

        String authHeader = "Bearer " + token;

        mockMvc.perform(get("/swagger-ui.html").header("Authorization", authHeader))
                .andExpect(status().isNotFound());

        MvcResult settingsResult = mockMvc.perform(get("/api/v1/worktime/settings")
                        .header("Authorization", authHeader))
                .andExpect(status().isOk())
                .andExpect(header().exists("ETag"))
                .andReturn();
        String etag = settingsResult.getResponse().getHeader("ETag");
        assertNotNull(etag);

        mockMvc.perform(get("/api/v1/worktime/settings")
                        .header("Authorization", authHeader)
                        .header("If-None-Match", etag))
                .andExpect(status().isNotModified());

        mockMvc.perform(get("/api/v1/reports/summary")
                        .param("type", "BAD")
                        .header("Authorization", authHeader))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/mcp/oauth/grants")
                        .header("Authorization", authHeader))
                .andExpect(status().isNotFound());
    }
}
