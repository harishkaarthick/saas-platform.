package com.saas.platform.auth;

import com.saas.platform.AbstractIntegrationTest;
import com.saas.platform.account.Membership;
import org.junit.jupiter.api.Test;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.test.web.servlet.MvcResult;
import org.mockito.ArgumentCaptor;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.saas.platform.integration.TestUtils.json;
import static com.saas.platform.integration.TestUtils.jsonRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class PasswordResetWorkflowIT extends AbstractIntegrationTest {
    @Test
    void resetUsesSingleUseEmailTokenAndGenericRequestResponse() throws Exception {
        Membership owner = testDataFactory.owner("password-reset-workspace");
        String email = owner.getAccount().getEmail();
        MvcResult loginResult = mockMvc.perform(jsonRequest(post("/api/auth/login"))
                        .content(json(objectMapper, Map.of("email", email, "password", "Password123!"))))
                .andExpect(status().isOk()).andReturn();
        jakarta.servlet.http.Cookie existingRefreshCookie = loginResult.getResponse().getCookie("NEXORA_REFRESH");
        assertThat(existingRefreshCookie).isNotNull();
        String expectedMessage = "If an account exists for this email, password reset instructions will be sent.";

        MvcResult requestResult = mockMvc.perform(jsonRequest(post("/api/auth/forgot-password"))
                        .content(json(objectMapper, Map.of("email", email))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(expectedMessage))
                .andReturn();
        String knownAccountResponse = requestResult.getResponse().getContentAsString();

        MvcResult unknownResult = mockMvc.perform(jsonRequest(post("/api/auth/forgot-password"))
                        .content(json(objectMapper, Map.of("email", "missing@example.test"))))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.message").value(expectedMessage))
                .andReturn();
        assertThat(unknownResult.getResponse().getContentAsString()).isEqualTo(knownAccountResponse);
        verify(mailSender, times(1)).send(any(SimpleMailMessage.class));

        ArgumentCaptor<SimpleMailMessage> messageCaptor = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(messageCaptor.capture());
        Matcher matcher = Pattern.compile("/reset-password#token=([A-Za-z0-9_-]+)")
                .matcher(messageCaptor.getValue().getText());
        assertThat(matcher.find()).isTrue();
        String token = matcher.group(1);

        mockMvc.perform(jsonRequest(post("/api/auth/reset-password"))
                        .content(json(objectMapper, Map.of("token", token, "password", "NewPassword123!"))))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/auth/refresh").cookie(existingRefreshCookie))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(jsonRequest(post("/api/auth/reset-password"))
                        .content(json(objectMapper, Map.of("token", token, "password", "AnotherPassword123!"))))
                .andExpect(status().isBadRequest());

        mockMvc.perform(jsonRequest(post("/api/auth/login"))
                        .content(json(objectMapper, Map.of("email", email, "password", "Password123!"))))
                .andExpect(status().isBadRequest());
        mockMvc.perform(jsonRequest(post("/api/auth/login"))
                        .content(json(objectMapper, Map.of("email", email, "password", "NewPassword123!"))))
                .andExpect(status().isOk());
        assertThat(knownAccountResponse).contains(expectedMessage);
    }
}
