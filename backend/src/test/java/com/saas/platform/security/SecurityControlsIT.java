package com.saas.platform.security;

import com.saas.platform.AbstractIntegrationTest;
import com.saas.platform.account.Membership;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import static com.saas.platform.integration.TestUtils.bearer;
import static com.saas.platform.integration.TestUtils.json;
import static com.saas.platform.integration.TestUtils.jsonRequest;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecurityControlsIT extends AbstractIntegrationTest {
    @Test
    void returns401ForMissingOrInvalidJwtAnd403ForRoleDeniedBilling() throws Exception {
        Membership member = testDataFactory.member("security-workspace");

        mockMvc.perform(get("/api/v1/organization"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/organization").header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(bearer(jsonRequest(post("/api/billing/portal-session"))
                        .content(json(objectMapper, java.util.Map.of("returnUrl", "https://app.example.test/billing"))),
                        testJwtFactory.workspaceToken(member)))
                .andExpect(status().isForbidden());
    }

    @Test
    void corsAndCsrfConfigurationAllowConfiguredFrontendOrigin() throws Exception {
        mockMvc.perform(options("/api/v1/organization")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000"));

        mockMvc.perform(options("/api/v1/organization")
                        .header(HttpHeaders.ORIGIN, "http://localhost:5173")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173"));
    }

    @Test
    void actuatorExposesOnlyMinimalHealthAndDoesNotExposeMetrics() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").isString())
                .andExpect(jsonPath("$.components").doesNotExist());

        mockMvc.perform(get("/actuator/metrics"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("Not found"))
                .andExpect(jsonPath("$.exception").doesNotExist());
    }

    @Test
    void workspaceMembersCannotWriteOrganizationOrWorkspaceSettings() throws Exception {
        Membership member = testDataFactory.member("member-write-guard");
        String token = testJwtFactory.workspaceToken(member);

        mockMvc.perform(bearer(jsonRequest(patch("/api/v1/organization")), token)
                        .content(json(objectMapper, java.util.Map.of("name", "Unauthorized change"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(bearer(jsonRequest(put("/api/v1/workspace-settings")), token)
                        .content(json(objectMapper, java.util.Map.of("dataRetentionDays", 1))))
                .andExpect(status().isForbidden());
    }
}
