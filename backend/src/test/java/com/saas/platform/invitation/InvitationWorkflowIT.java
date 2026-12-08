package com.saas.platform.invitation;

import com.saas.platform.AbstractIntegrationTest;
import com.saas.platform.account.Membership;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

import java.util.Map;

import static com.saas.platform.integration.TestUtils.bearer;
import static com.saas.platform.integration.TestUtils.json;
import static com.saas.platform.integration.TestUtils.jsonRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InvitationWorkflowIT extends AbstractIntegrationTest {
    @Test
    void sendValidateAcceptDeclineAndDuplicateInvitationWorkflows() throws Exception {
        Membership owner = testDataFactory.owner("invite-workspace");
        Membership inviteeExistingAccount = testDataFactory.member("existing-account-workspace");
        String ownerToken = testJwtFactory.workspaceToken(owner);

        String inviteBody = mockMvc.perform(bearer(jsonRequest(post("/api/v1/organization/invites")), ownerToken)
                        .content(json(objectMapper, Map.of("email", inviteeExistingAccount.getAccount().getEmail(), "role", "AGENT"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.invitationUrl").isString())
                .andReturn().getResponse().getContentAsString();

        Mockito.verify(mailSender).send(Mockito.any(jakarta.mail.internet.MimeMessage.class));
        String token = objectMapper.readTree(inviteBody).path("invitationUrl").asText().replace("/accept-invite?token=", "");

        mockMvc.perform(get("/api/v1/invitations/" + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workspaceId").value("invite-workspace"))
                .andExpect(jsonPath("$.accountExists").value(true));

        mockMvc.perform(bearer(jsonRequest(post("/api/v1/organization/invites")), ownerToken)
                        .content(json(objectMapper, Map.of("email", inviteeExistingAccount.getAccount().getEmail(), "role", "AGENT"))))
                .andExpect(status().isConflict());

        mockMvc.perform(bearer(post("/api/v1/invitations/" + token + "/accept"), testJwtFactory.workspaceToken(inviteeExistingAccount)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.workspaceId").value("invite-workspace"));

        assertThat(jdbcTemplate.queryForObject("select count(*) from memberships where tenant_id = 'invite-workspace'", Integer.class))
                .isEqualTo(2);

        String declineBody = mockMvc.perform(bearer(jsonRequest(post("/api/v1/organization/invites")), ownerToken)
                        .content(json(objectMapper, Map.of("email", "decline@example.test", "role", "USER"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String declineToken = objectMapper.readTree(declineBody).path("invitationUrl").asText().replace("/accept-invite?token=", "");

        mockMvc.perform(bearer(post("/api/v1/invitations/" + declineToken + "/decline"), ownerToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));
    }

    @Test
    void emailVerificationRequiresTheInvitationTokenAndVerifiesOnlyItsRecipient() throws Exception {
        Membership owner = testDataFactory.owner("verify-invite-workspace");
        String ownerToken = testJwtFactory.workspaceToken(owner);
        String email = "new-invitee@example.test";

        String inviteBody = mockMvc.perform(bearer(jsonRequest(post("/api/v1/organization/invites")), ownerToken)
                        .content(json(objectMapper, Map.of("email", email, "role", "USER"))))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String token = objectMapper.readTree(inviteBody).path("invitationUrl").asText()
                .replace("/accept-invite?token=", "");

        mockMvc.perform(jsonRequest(post("/api/v1/invitations/" + token + "/accept"))
                        .content(json(objectMapper, Map.of("password", "InvitePassword123!"))))
                .andExpect(status().isAccepted());

        assertThat(jdbcTemplate.queryForObject(
                "select email_verified from accounts where email = ?", Boolean.class, email)).isFalse();

        mockMvc.perform(jsonRequest(post("/api/auth/verify-email"))
                        .content(json(objectMapper, Map.of("token", token))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.emailVerified").value(true));

        assertThat(jdbcTemplate.queryForObject(
                "select email_verified from accounts where email = ?", Boolean.class, email)).isTrue();

        mockMvc.perform(post("/api/v1/invitations/" + token + "/accept"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.email").value(email));
    }
}
