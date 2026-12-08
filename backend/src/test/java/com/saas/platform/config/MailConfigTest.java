package com.saas.platform.config;

import org.junit.jupiter.api.Test;
import org.springframework.boot.mail.autoconfigure.MailProperties;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MailConfigTest {
    private final MailConfig mailConfig = new MailConfig();

    @Test
    void productionRequiresSmtpCredentials() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        assertThatThrownBy(() -> mailConfig.javaMailSender(new MailProperties(), environment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SMTP_USERNAME and SMTP_PASSWORD");
    }

    @Test
    void nonProductionCanUseTheRedactedLoggingSender() {
        assertThat(mailConfig.javaMailSender(new MailProperties(), new MockEnvironment()))
                .isInstanceOf(MailConfig.LoggingJavaMailSender.class);
    }
}
