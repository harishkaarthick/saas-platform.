package com.saas.platform.user;

import com.saas.platform.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;

import javax.sql.DataSource;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

public class UserProfileControllerIT extends AbstractIntegrationTest {
    @Autowired TestRestTemplate restTemplate;
    @Autowired DataSource dataSource;

    @BeforeEach void setUp() {
        new JdbcTemplate(dataSource).execute("TRUNCATE TABLE memberships, accounts, audit_logs, workspace_settings, tickets, users, tenants CASCADE");
    }

    @Test
    void shouldReturnAndUpdateCurrentUserProfile() {
        SignupSession session = signup("tenant-a", "owner@a.example.com");
        ResponseEntity<String> updated = restTemplate.exchange("/api/v1/profile", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("firstName", "Maya", "lastName", "Owner"), bearer(session.token())), String.class);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody()).contains("Maya", "Owner", session.email());
        Mockito.verify(mailSender, Mockito.never()).send(Mockito.any(SimpleMailMessage.class));
    }

    @Test
    void shouldRequireCurrentPasswordForPasswordChange() {
        SignupSession session = signup("tenant-a", "owner@a.example.com");
        ResponseEntity<String> response = restTemplate.exchange("/api/v1/profile", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("newPassword", "newpassword123"), bearer(session.token())), String.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        Mockito.verify(mailSender, Mockito.never()).send(Mockito.any(SimpleMailMessage.class));
    }

    @Test
    void successfulPasswordChangeSendsOnePostCommitSecurityNotification() {
        SignupSession session = signup("tenant-a", "owner@a.example.com");
        ResponseEntity<String> response = restTemplate.exchange("/api/v1/profile", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("currentPassword", "password123", "newPassword", "newpassword123"),
                        bearer(session.token())), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        ArgumentCaptor<SimpleMailMessage> notification = ArgumentCaptor.forClass(SimpleMailMessage.class);
        Mockito.verify(mailSender, Mockito.times(1)).send(notification.capture());
        assertThat(notification.getValue().getTo()).containsExactly(session.email());
        assertThat(notification.getValue().getSubject()).contains("password changed");
        assertThat(notification.getValue().getText()).contains("If you did not make this change");
    }

    @Test
    void shouldRequireCurrentPasswordBeforeChangingAccountEmail() {
        SignupSession session = signup("tenant-a", "owner@a.example.com");
        String updatedEmail = session.email().replace("owner+", "new-owner+");
        ResponseEntity<String> denied = restTemplate.exchange("/api/v1/profile", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("email", updatedEmail), bearer(session.token())), String.class);
        assertThat(denied.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);

        ResponseEntity<String> updated = restTemplate.exchange("/api/v1/profile", HttpMethod.PATCH,
                new HttpEntity<>(Map.of("email", "New-Owner+" + session.suffix() + "@a.example.com", "currentPassword", "password123"), bearer(session.token())), String.class);
        assertThat(updated.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(updated.getBody()).contains(updatedEmail);

        ResponseEntity<String> oldSession = restTemplate.exchange("/api/v1/profile", HttpMethod.GET,
                new HttpEntity<>(bearer(session.token())), String.class);
        assertThat(oldSession.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);

        ArgumentCaptor<SimpleMailMessage> messages = ArgumentCaptor.forClass(SimpleMailMessage.class);
        Mockito.verify(mailSender, Mockito.times(1)).send(messages.capture());
        assertThat(messages.getValue().getTo()).containsExactly(updatedEmail);
        String verificationMessage = messages.getValue().getText();
        String verificationToken = verificationMessage.substring(verificationMessage.indexOf("#token=") + "#token=".length()).split("\\s")[0];
        restTemplate.postForEntity("/api/auth/verify-email", Map.of("token", verificationToken), Map.class);
        ResponseEntity<Map> relogin = restTemplate.postForEntity("/api/auth/login",
                Map.of("email", updatedEmail, "password", "password123"), Map.class);
        assertThat(relogin.getStatusCode()).isEqualTo(HttpStatus.OK);
    }

    private SignupSession signup(String tenantId, String email) {
        String suffix = java.util.UUID.randomUUID().toString().substring(0, 8);
        String isolatedTenantId = tenantId + "-" + suffix;
        String isolatedEmail = email.replace("@", "+" + suffix + "@");
        ResponseEntity<Map> created = restTemplate.postForEntity("/api/auth/signup",
                Map.of("tenantId", isolatedTenantId, "tenantName", isolatedTenantId, "email", isolatedEmail, "password", "password123", "firstName", "Test", "lastName", "User"), Map.class);
        assertThat(created.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        ArgumentCaptor<SimpleMailMessage> message = ArgumentCaptor.forClass(SimpleMailMessage.class);
        Mockito.verify(mailSender, Mockito.times(1)).send(message.capture());
        assertThat(message.getValue().getTo()).containsExactly(isolatedEmail);
        String text = message.getValue().getText();
        String token = text.substring(text.indexOf("#token=") + "#token=".length()).split("\\s")[0];
        ResponseEntity<Map> verified = restTemplate.postForEntity("/api/auth/verify-email", Map.of("token", token), Map.class);
        assertThat(verified.getStatusCode()).isEqualTo(HttpStatus.OK);
        ResponseEntity<Map> login = restTemplate.postForEntity("/api/auth/login",
                Map.of("email", isolatedEmail, "password", "password123"), Map.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        Mockito.clearInvocations(mailSender);
        return new SignupSession((String) login.getBody().get("token"), isolatedEmail, suffix);
    }

    private record SignupSession(String token, String email, String suffix) {}

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }
}
