package com.saas.platform.auth;

import com.saas.platform.AbstractIntegrationTest;
import com.saas.platform.account.AccountRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static com.saas.platform.integration.TestUtils.json;
import static com.saas.platform.integration.TestUtils.jsonRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthWorkflowIT extends AbstractIntegrationTest {
    @Test
    void refreshRequiresAnAuthenticatedBearerToken() throws Exception {
        mockMvc.perform(post("/api/auth/refresh"))
            .andExpect(status().isUnauthorized());
    }

    @Autowired AccountRepository accountRepository;
    @Autowired JwtTokenProvider tokenProvider;

    @org.springframework.beans.factory.annotation.Value("${app.company-name}")
    String configuredCompanyName;

    @Test
    void integrationProfileProvidesRequiredCompanyBranding() {
        assertThat(configuredCompanyName).isEqualTo("Nexora Test");
    }

    @Test
    void signupRequiresSingleUseEmailVerificationBeforeLogin() throws Exception {
        String email = "owner-auth@example.test";
        Map<String, Object> signup = Map.of(
                "tenantName", "Acme Support",
                "workspaceId", "acme-support",
                "email", email,
                "password", "Password123!",
                "firstName", "Ava",
                "lastName", "Owner");

        mockMvc.perform(jsonRequest(post("/api/auth/register-workspace"))
                        .content(json(objectMapper, signup)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.verificationRequired").value(true));

        assertThat(accountRepository.existsByEmailIgnoreCase(email)).isTrue();
        assertThat(accountRepository.findByEmailIgnoreCase(email).orElseThrow().isEmailVerified()).isFalse();
        assertThat(jdbcTemplate.queryForObject("select count(*) from tenants where id = 'acme-support'", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("select count(*) from memberships where tenant_id = 'acme-support' and role = 'OWNER'", Integer.class)).isEqualTo(1);

        mockMvc.perform(jsonRequest(post("/api/auth/login"))
                        .content(json(objectMapper, Map.of("email", email, "password", "Password123!"))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.error").value("Verify your email before signing in"));

        mockMvc.perform(jsonRequest(post("/api/auth/resend-verification"))
                        .content(json(objectMapper, Map.of("email", email))))
                .andExpect(status().isAccepted());
        mockMvc.perform(jsonRequest(post("/api/auth/resend-verification"))
                        .content(json(objectMapper, Map.of("email", "unknown@example.test"))))
                .andExpect(status().isAccepted());

        ArgumentCaptor<SimpleMailMessage> messageCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        Mockito.verify(mailSender, Mockito.times(1)).send(messageCaptor.capture());
        String messageText = messageCaptor.getValue().getText();
        String token = messageText.substring(messageText.indexOf("#token=") + "#token=".length()).split("\\s")[0];
        assertThat(token).isNotBlank();

        mockMvc.perform(jsonRequest(post("/api/auth/verify-email"))
                        .content(json(objectMapper, Map.of("token", token))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.emailVerified").value(true));

        mockMvc.perform(jsonRequest(post("/api/auth/verify-email"))
                        .content(json(objectMapper, Map.of("token", token))))
                .andExpect(status().isBadRequest());

        MvcResult loginResult = mockMvc.perform(jsonRequest(post("/api/auth/login"))
                        .content(json(objectMapper, Map.of("email", email, "password", "Password123!"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.needsWorkspaceSelection").value(false))
                .andExpect(jsonPath("$.selectedWorkspaceId").value("acme-support"))
                .andReturn();
        String loginToken = objectMapper.readTree(loginResult.getResponse().getContentAsString()).path("token").asText();
        assertThat(tokenProvider.validateToken(loginToken)).isTrue();
        jakarta.servlet.http.Cookie refreshCookie = loginResult.getResponse().getCookie("NEXORA_REFRESH");
        assertThat(refreshCookie).isNotNull();
        assertThat(refreshCookie.isHttpOnly()).isTrue();
        assertThat(refreshCookie.getSecure()).isFalse();
        assertThat(loginResult.getResponse().getHeader("Set-Cookie")).contains("Path=/api", "SameSite=Lax", "HttpOnly");
        assertThat(refreshCookie.getValue()).isNotEqualTo(loginToken);

        MvcResult firstRotation = mockMvc.perform(post("/api/auth/refresh").cookie(refreshCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.selectedWorkspaceId").value("acme-support"))
                .andReturn();
        jakarta.servlet.http.Cookie rotatedCookie = firstRotation.getResponse().getCookie("NEXORA_REFRESH");
        assertThat(rotatedCookie).isNotNull();
        assertThat(rotatedCookie.getValue()).isNotEqualTo(refreshCookie.getValue());
        assertThat(jdbcTemplate.queryForObject("""
                SELECT count(*) FROM auth_refresh_tokens old_token
                JOIN auth_refresh_tokens replacement ON replacement.id = old_token.replaced_by
                WHERE old_token.used_at IS NOT NULL AND replacement.family_id = old_token.family_id
                """, Integer.class)).isEqualTo(1);

        mockMvc.perform(post("/api/auth/refresh").cookie(refreshCookie))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/auth/refresh").cookie(rotatedCookie))
                .andExpect(status().isUnauthorized()); // reuse revokes the family

        MvcResult newLogin = mockMvc.perform(jsonRequest(post("/api/auth/login"))
                        .content(json(objectMapper, Map.of("email", email, "password", "Password123!"))))
                .andExpect(status().isOk())
                .andReturn();
        jakarta.servlet.http.Cookie logoutCookie = newLogin.getResponse().getCookie("NEXORA_REFRESH");
        assertThat(logoutCookie).isNotNull();
        mockMvc.perform(post("/api/auth/logout").cookie(logoutCookie))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/auth/refresh").cookie(logoutCookie))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsDuplicateEmailInvalidCredentialsAndInvalidJwt() throws Exception {
        Map<String, Object> signup = Map.of(
                "tenantName", "Dup Workspace",
                "workspaceId", "dup-workspace",
                "email", "duplicate@example.test",
                "password", "Password123!");

        mockMvc.perform(jsonRequest(post("/api/auth/register-workspace")).content(json(objectMapper, signup)))
                .andExpect(status().isAccepted());

        mockMvc.perform(jsonRequest(post("/api/auth/register-workspace")).content(json(objectMapper, signup)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Email already registered"));

        String messageText = Mockito.mockingDetails(mailSender).getInvocations().stream()
                .filter(invocation -> invocation.getMethod().getName().equals("send"))
                .map(invocation -> (SimpleMailMessage) invocation.getArgument(0))
                .map(SimpleMailMessage::getText).findFirst().orElseThrow();
        String verificationToken = messageText.substring(messageText.indexOf("#token=") + "#token=".length()).split("\\s")[0];
        mockMvc.perform(jsonRequest(post("/api/auth/verify-email"))
                        .content(json(objectMapper, Map.of("token", verificationToken))))
                .andExpect(status().isOk());
        mockMvc.perform(jsonRequest(post("/api/auth/login"))
                        .content(json(objectMapper, Map.of("email", "duplicate@example.test", "password", "wrong"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid credentials"));

        mockMvc.perform(post("/api/auth/refresh").cookie(new jakarta.servlet.http.Cookie("NEXORA_REFRESH", "not-a-token")))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void expiredVerificationTokenIsRejectedWithoutVerifyingAccount() throws Exception {
        String email = "expired-verification@example.test";
        mockMvc.perform(jsonRequest(post("/api/auth/register-workspace"))
                        .content(json(objectMapper, Map.of(
                                "tenantName", "Expiry Workspace",
                                "workspaceId", "expiry-workspace",
                                "email", email,
                                "password", "Password123!"))))
                .andExpect(status().isAccepted());

        ArgumentCaptor<SimpleMailMessage> messageCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        Mockito.verify(mailSender).send(messageCaptor.capture());
        String body = messageCaptor.getValue().getText();
        String token = body.substring(body.indexOf("#token=") + "#token=".length()).split("\\s")[0];
        jdbcTemplate.update("UPDATE account_email_verification_tokens SET expires_at = NOW() - INTERVAL '1 second' " +
                "WHERE account_id = (SELECT id FROM accounts WHERE email = ?)", email);

        mockMvc.perform(jsonRequest(post("/api/auth/verify-email"))
                        .content(json(objectMapper, Map.of("token", token))))
                .andExpect(status().isBadRequest());
        assertThat(accountRepository.findByEmailIgnoreCase(email).orElseThrow().isEmailVerified()).isFalse();
    }

    @Test
    void malformedEmailReturnsClientErrorInsteadOfInternalServerError() throws Exception {
        mockMvc.perform(jsonRequest(post("/api/auth/register-workspace"))
                        .content(json(objectMapper, Map.of(
                                "tenantName", "Invalid Email Workspace",
                                "workspaceId", "invalid-email-workspace",
                                "email", "not-an-email",
                                "password", "Password123!"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid request"));
    }
}
