package com.saas.platform.auth;

import com.saas.platform.AbstractIntegrationTest;
import com.saas.platform.account.AccountRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.Map;

import static com.saas.platform.integration.TestUtils.json;
import static com.saas.platform.integration.TestUtils.jsonRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthWorkflowIT extends AbstractIntegrationTest {
    @Autowired AccountRepository accountRepository;
    @Autowired JwtTokenProvider tokenProvider;

    @Test
    void registerLoginRefreshAndVerifyEmailPersistRealWorkspaceIdentity() throws Exception {
        String email = "owner-auth@example.test";
        Map<String, Object> signup = Map.of(
                "tenantName", "Acme Support",
                "workspaceId", "acme-support",
                "email", email,
                "password", "Password123!",
                "firstName", "Ava",
                "lastName", "Owner");

        String registerBody = mockMvc.perform(jsonRequest(post("/api/auth/register-workspace"))
                        .content(json(objectMapper, signup)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.selectedWorkspaceId").value("acme-support"))
                .andExpect(jsonPath("$.role").value("OWNER"))
                .andReturn().getResponse().getContentAsString();

        String token = objectMapper.readTree(registerBody).path("token").asText();
        assertThat(tokenProvider.validateToken(token)).isTrue();
        assertThat(accountRepository.existsByEmailIgnoreCase(email)).isTrue();
        assertThat(jdbcTemplate.queryForObject("select count(*) from tenants where id = 'acme-support'", Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("select count(*) from memberships where tenant_id = 'acme-support' and role = 'OWNER'", Integer.class)).isEqualTo(1);

        mockMvc.perform(jsonRequest(post("/api/auth/login"))
                        .content(json(objectMapper, Map.of("email", email, "password", "Password123!"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.needsWorkspaceSelection").value(false))
                .andExpect(jsonPath("$.selectedWorkspaceId").value("acme-support"));

        mockMvc.perform(post("/api/auth/refresh").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isString())
                .andExpect(jsonPath("$.selectedWorkspaceId").value("acme-support"));

        mockMvc.perform(jsonRequest(post("/api/auth/verify-email"))
                        .content(json(objectMapper, Map.of("email", email))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailVerified").value(true));

        assertThat(accountRepository.findByEmailIgnoreCase(email).orElseThrow().isEmailVerified()).isTrue();
    }

    @Test
    void rejectsDuplicateEmailInvalidCredentialsAndInvalidJwt() throws Exception {
        Map<String, Object> signup = Map.of(
                "tenantName", "Dup Workspace",
                "workspaceId", "dup-workspace",
                "email", "duplicate@example.test",
                "password", "Password123!");

        mockMvc.perform(jsonRequest(post("/api/auth/signup")).content(json(objectMapper, signup)))
                .andExpect(status().isOk());

        mockMvc.perform(jsonRequest(post("/api/auth/signup")).content(json(objectMapper, signup)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Email already registered"));

        mockMvc.perform(jsonRequest(post("/api/auth/login"))
                        .content(json(objectMapper, Map.of("email", "duplicate@example.test", "password", "wrong"))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid credentials"));

        mockMvc.perform(post("/api/auth/refresh").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }
}
