package com.saas.platform;

import tools.jackson.databind.ObjectMapper;
import com.saas.platform.integration.TestContainerConfiguration;
import com.saas.platform.integration.TestDataFactory;
import com.saas.platform.integration.TestJwtFactory;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mockito;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Properties;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@AutoConfigureMockMvc
@AutoConfigureTestRestTemplate
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("integration-test")
public abstract class AbstractIntegrationTest {

    @Autowired protected MockMvc mockMvc;
    @Autowired protected ObjectMapper objectMapper;
    @Autowired protected JdbcTemplate jdbcTemplate;
    @Autowired protected TestDataFactory testDataFactory;
    @Autowired protected TestJwtFactory testJwtFactory;
    @Autowired(required = false) protected RabbitAdmin rabbitAdmin;

    @MockitoBean protected JavaMailSender mailSender;

    @BeforeEach
    void resetIntegrationState() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE
                  usage_cycle_snapshots, payment_methods, invoices, subscriptions,
                  organization_invites, auth_refresh_tokens, password_reset_tokens,
                  account_email_verification_tokens, memberships, accounts, audit_logs, api_keys,
                  ai_dead_letter_jobs, outbox_dead_letter, outbox_events, subscription_audit,
                  processed_events, ticket_activities, tickets, users, workspace_settings, tenants
                RESTART IDENTITY CASCADE
                """);
        Mockito.reset(mailSender);
        Mockito.when(mailSender.createMimeMessage())
                .thenReturn(new MimeMessage(Session.getInstance(new Properties())));
    }

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        TestContainerConfiguration.start();
        registry.add("spring.datasource.url", TestContainerConfiguration.POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", TestContainerConfiguration.POSTGRES::getUsername);
        registry.add("spring.datasource.password", TestContainerConfiguration.POSTGRES::getPassword);
        registry.add("spring.data.redis.host", TestContainerConfiguration.REDIS::getHost);
        registry.add("spring.data.redis.port", TestContainerConfiguration.REDIS::getFirstMappedPort);
        registry.add("spring.rabbitmq.host", TestContainerConfiguration.RABBITMQ::getHost);
        registry.add("spring.rabbitmq.port", TestContainerConfiguration.RABBITMQ::getAmqpPort);
        registry.add("spring.rabbitmq.username", TestContainerConfiguration.RABBITMQ::getAdminUsername);
        registry.add("spring.rabbitmq.password", TestContainerConfiguration.RABBITMQ::getAdminPassword);
    }
}
