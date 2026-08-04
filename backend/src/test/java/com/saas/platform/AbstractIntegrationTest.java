package com.saas.platform;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saas.platform.integration.TestContainerConfiguration;
import com.saas.platform.integration.TestDataFactory;
import com.saas.platform.integration.TestJwtFactory;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.Mockito;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Properties;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
@AutoConfigureMockMvc
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@ActiveProfiles("integration-test")
public abstract class AbstractIntegrationTest {

    @Container
    static final org.testcontainers.containers.PostgreSQLContainer<?> postgres = TestContainerConfiguration.POSTGRES;

    @Container
    static final org.testcontainers.containers.GenericContainer<?> redis = TestContainerConfiguration.REDIS;

    @Container
    static final org.testcontainers.containers.RabbitMQContainer rabbitmq = TestContainerConfiguration.RABBITMQ;

    @Autowired protected MockMvc mockMvc;
    @Autowired protected ObjectMapper objectMapper;
    @Autowired protected JdbcTemplate jdbcTemplate;
    @Autowired protected TestDataFactory testDataFactory;
    @Autowired protected TestJwtFactory testJwtFactory;
    @Autowired(required = false) protected RabbitAdmin rabbitAdmin;

    @MockBean protected JavaMailSender mailSender;

    @BeforeEach
    void resetIntegrationState() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE
                  usage_cycle_snapshots, payment_methods, invoices, subscriptions,
                  organization_invites, memberships, accounts, audit_logs, api_keys,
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
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", redis::getFirstMappedPort);
        registry.add("spring.rabbitmq.host", rabbitmq::getHost);
        registry.add("spring.rabbitmq.port", rabbitmq::getAmqpPort);
        registry.add("spring.rabbitmq.username", rabbitmq::getAdminUsername);
        registry.add("spring.rabbitmq.password", rabbitmq::getAdminPassword);
        registry.add("spring.flyway.enabled", () -> "false");
    }
}
