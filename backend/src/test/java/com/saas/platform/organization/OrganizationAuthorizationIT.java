package com.saas.platform.organization;

import com.saas.platform.AbstractIntegrationTest;
import com.saas.platform.account.Membership;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.saas.platform.integration.TestUtils.bearer;
import static com.saas.platform.integration.TestUtils.json;
import static com.saas.platform.integration.TestUtils.jsonRequest;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class OrganizationAuthorizationIT extends AbstractIntegrationTest {
    @Test
    void ownerCanDeactivateWorkspaceButMemberCannot() throws Exception {
        Membership owner = testDataFactory.owner("org-auth");
        Membership member = testDataFactory.member("org-auth");

        mockMvc.perform(bearer(jsonRequest(delete("/api/v1/organization")), testJwtFactory.workspaceToken(member))
                        .content(json(objectMapper, Map.of("confirmationName", "Workspace org-auth"))))
                .andExpect(status().isForbidden());

        mockMvc.perform(bearer(jsonRequest(delete("/api/v1/organization")), testJwtFactory.workspaceToken(owner))
                        .content(json(objectMapper, Map.of("confirmationName", "Workspace org-auth"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DEACTIVATED"));
    }

    @Test
    void organizationEndpointRequiresAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/organization"))
                .andExpect(status().isUnauthorized());
    }
}
