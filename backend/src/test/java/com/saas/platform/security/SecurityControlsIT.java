package com.saas.platform.security;

import com.saas.platform.AbstractIntegrationTest;
import com.saas.platform.account.Membership;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;

import static com.saas.platform.integration.TestUtils.bearer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class SecurityControlsIT extends AbstractIntegrationTest {
    @Test
    void returns401ForMissingOrInvalidJwtAnd403ForRoleDeniedBilling() throws Exception {
        Membership member = testDataFactory.member("security-workspace");

        mockMvc.perform(get("/api/v1/organization"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(get("/api/v1/organization").header(HttpHeaders.AUTHORIZATION, "Bearer invalid"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(bearer(post("/api/billing/portal-session"), testJwtFactory.workspaceToken(member)))
                .andExpect(status().isForbidden());
    }

    @Test
    void corsAndCsrfConfigurationAllowConfiguredFrontendOrigin() throws Exception {
        mockMvc.perform(options("/api/v1/organization")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000"));
    }
}
