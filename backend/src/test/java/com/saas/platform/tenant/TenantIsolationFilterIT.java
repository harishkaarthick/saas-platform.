package com.saas.platform.tenant;

import com.saas.platform.AbstractIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.http.*;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves tenant isolation is enforced from a verified JWT claim (via the Hibernate
 * tenantFilter, activated in TenantFilterActivationFilter) and cannot be spoofed by
 * request input. There is deliberately no test here that sets an X-Tenant-ID header -
 * that header is no longer trusted anywhere in the request path.
 */
public class TenantIsolationFilterIT extends AbstractIntegrationTest {

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private DataSource dataSource;

    @BeforeEach
    void setUp() {
        JdbcTemplate jdbc = new JdbcTemplate(dataSource);
        jdbc.execute("TRUNCATE TABLE memberships, accounts, tickets, users, tenants CASCADE");
    }

    private String signupAndGetToken(String tenantId, String tenantName, String email) {
        Map<String, String> request = Map.of("tenantId", tenantId, "tenantName", tenantName, "email", email,
            "password", "password123", "firstName", "Test", "lastName", "User");
        ResponseEntity<Map> response = restTemplate.postForEntity(
            "/api/auth/signup", request, Map.class);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.ACCEPTED);
        String verificationToken = mailToken();
        restTemplate.postForEntity("/api/auth/verify-email", Map.of("token", verificationToken), Map.class);
        ResponseEntity<Map> login = restTemplate.postForEntity("/api/auth/login",
                Map.of("email", email, "password", "password123"), Map.class);
        assertThat(login.getStatusCode()).isEqualTo(HttpStatus.OK);
        return (String) login.getBody().get("token");
    }

    private String mailToken() {
        org.mockito.ArgumentCaptor<org.springframework.mail.SimpleMailMessage> message =
                org.mockito.ArgumentCaptor.forClass(org.springframework.mail.SimpleMailMessage.class);
        org.mockito.Mockito.verify(mailSender, org.mockito.Mockito.atLeastOnce()).send(message.capture());
        String text = message.getValue().getText();
        return text.substring(text.indexOf("#token=") + "#token=".length()).split("\\s")[0];
    }

    private HttpHeaders bearer(String token) {
        HttpHeaders headers = new HttpHeaders();
        headers.setBearerAuth(token);
        return headers;
    }

    @Test
    void shouldIsolateTenantData_derivedFromJwtClaim_notFromClientInput() {
        String tokenA = signupAndGetToken("tenant-a", "Tenant A", "owner@a.example.com");
        String tokenB = signupAndGetToken("tenant-b", "Tenant B", "owner@b.example.com");

        restTemplate.exchange("/api/tickets", HttpMethod.POST,
            new HttpEntity<>(Map.of("title", "A's Issue", "description", "d", "priority", "HIGH"), bearer(tokenA)),
            String.class);
        restTemplate.exchange("/api/tickets", HttpMethod.POST,
            new HttpEntity<>(Map.of("title", "B's Issue", "description", "d", "priority", "MEDIUM"), bearer(tokenB)),
            String.class);

        ResponseEntity<String> responseA = restTemplate.exchange(
            "/api/tickets?size=100", HttpMethod.GET, new HttpEntity<>(bearer(tokenA)), String.class);

        assertThat(responseA.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(responseA.getBody()).contains("A's Issue");
        assertThat(responseA.getBody()).doesNotContain("B's Issue");
        assertThat(responseA.getBody()).contains("\"totalElements\":1");
    }

    @Test
    void shouldRejectRequest_withoutAnyToken() {
        ResponseEntity<String> response = restTemplate.getForEntity("/api/tickets", String.class);
        assertThat(response.getStatusCode()).isIn(HttpStatus.UNAUTHORIZED, HttpStatus.FORBIDDEN);
    }

    @Test
    void shouldPreventTenantA_fromAccessingTenantBTicket_byId_evenWithGuessedUuid() {
        String tokenA = signupAndGetToken("tenant-a", "Tenant A", "owner@a.example.com");
        String tokenB = signupAndGetToken("tenant-b", "Tenant B", "owner@b.example.com");

        ResponseEntity<Map> createResponse = restTemplate.exchange(
            "/api/tickets", HttpMethod.POST,
            new HttpEntity<>(Map.of("title", "Confidential", "description", "d", "priority", "HIGH"), bearer(tokenB)),
            Map.class);
        String ticketId = (String) createResponse.getBody().get("id");

        ResponseEntity<String> response = restTemplate.exchange(
            "/api/tickets/" + ticketId, HttpMethod.GET,
            new HttpEntity<>(bearer(tokenA)), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void shouldNotTrustAnyClientSuppliedTenantHeader_evenIfPresentAlongsideAValidToken() {
        // Tenant A's own valid token, but with a spoofed header pointing at tenant B.
        // The old (buggy) implementation derived tenant scope from this header; the
        // fix must ignore it entirely and use only the JWT claim.
        String tokenA = signupAndGetToken("tenant-a", "Tenant A", "owner@a.example.com");
        String tokenB = signupAndGetToken("tenant-b", "Tenant B", "owner@b.example.com");

        restTemplate.exchange("/api/tickets", HttpMethod.POST,
            new HttpEntity<>(Map.of("title", "B's Private Issue", "description", "d", "priority", "LOW"), bearer(tokenB)),
            String.class);

        HttpHeaders headers = bearer(tokenA);
        headers.set("X-Tenant-ID", "tenant-b");

        ResponseEntity<String> response = restTemplate.exchange(
            "/api/tickets", HttpMethod.GET, new HttpEntity<>(headers), String.class);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(response.getBody()).doesNotContain("B's Private Issue");
    }
}
