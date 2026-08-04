package com.saas.platform.workspace;

import com.saas.platform.AbstractIntegrationTest;
import com.saas.platform.account.Membership;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.saas.platform.integration.TestUtils.bearer;
import static com.saas.platform.integration.TestUtils.json;
import static com.saas.platform.integration.TestUtils.jsonRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class WorkspaceWorkflowIT extends AbstractIntegrationTest {
    @Test
    void ownerCanViewUpdateAndSwitchWorkspace() throws Exception {
        Membership first = testDataFactory.owner("workspace-one");
        Membership second = testDataFactory.addMembership(first.getAccount(), "workspace-two", com.saas.platform.user.UserRole.ADMIN);
        String token = testJwtFactory.workspaceToken(first);

        mockMvc.perform(bearer(get("/api/v1/organization"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("workspace-one"));

        mockMvc.perform(bearer(jsonRequest(patch("/api/v1/organization")), token)
                        .content(json(objectMapper, Map.of("name", "Renamed Workspace", "billingEmail", "billing@example.test"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed Workspace"))
                .andExpect(jsonPath("$.billingEmail").value("billing@example.test"));

        mockMvc.perform(bearer(get("/api/v1/workspaces"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        mockMvc.perform(bearer(post("/api/v1/workspaces/" + second.getTenant().getId() + "/select"), token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.selectedWorkspaceId").value("workspace-two"))
                .andExpect(jsonPath("$.role").value("ADMIN"));

        assertThat(jdbcTemplate.queryForObject("select name from tenants where id = 'workspace-one'", String.class))
                .isEqualTo("Renamed Workspace");
    }

    @Test
    void workspaceSelectionRejectsNonMember() throws Exception {
        Membership owner = testDataFactory.owner("owned-workspace");
        testDataFactory.owner("other-workspace");

        mockMvc.perform(bearer(post("/api/v1/workspaces/other-workspace/select"), testJwtFactory.workspaceToken(owner)))
                .andExpect(status().isForbidden());
    }
}
