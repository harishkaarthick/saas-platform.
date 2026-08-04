package com.saas.platform.config;

import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.mail.MailProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessagePreparator;

import java.io.ByteArrayOutputStream;
import java.util.Properties;

/**
 * Builds the {@link JavaMailSender} bean from the {@code spring.mail.*} properties.
 *
 * <p>Previously this bean was created with {@code new JavaMailSenderImpl()} and no
 * further configuration. Declaring an explicit {@code JavaMailSender} bean disables
 * Spring Boot's {@code MailSenderAutoConfiguration}, which is normally what binds
 * {@code spring.mail.host}, {@code port}, {@code username}, {@code password} and
 * {@code properties} (e.g. STARTTLS) from application.yml onto the sender.
 *
 * <p><b>Root cause of the startup failure:</b> {@code MailSenderAutoConfiguration} carries
 * {@code @ConditionalOnMissingBean(MailSender.class)} at the *class* level, alongside
 * {@code @EnableConfigurationProperties(MailProperties.class)} on that same class. Because
 * this class already defines a {@code JavaMailSender} bean, Spring Boot backs off the whole
 * autoconfiguration class - including the {@code MailProperties} registration - not just the
 * {@code JavaMailSenderImpl} bean it would otherwise have created. That left nothing to supply
 * the {@code MailProperties} bean this class's {@code javaMailSender} method depends on,
 * causing {@code UnsatisfiedDependencyException} at startup.
 *
 * <p>The fix is to explicitly re-enable {@link MailProperties} here via
 * {@code @EnableConfigurationProperties}, which binds {@code spring.mail.*} from
 * application.yml onto a {@code MailProperties} bean regardless of whether the
 * auto-configuration backed off.
 *
 * <p><b>No-credentials fallback:</b> {@code spring.mail.username}/{@code password} default to
 * empty strings (see application.yml), which is normal for local development where nobody has
 * configured a real mailbox. Handing an empty username/password to {@code JavaMailSenderImpl}
 * against a real SMTP host (e.g. {@code smtp.gmail.com}) makes every send attempt fail with
 * {@code AuthenticationFailedException}, which - by design elsewhere in this codebase - is
 * surfaced as a loud failure instead of swallowed (see
 * {@code InvitationService.sendInviteEmail}). That is correct behavior in an environment that is
 * actually supposed to send mail, but it means invite creation is 500-ing purely because no SMTP
 * credentials were ever configured. Rather than weaken that "fail loudly" contract, when no
 * username is configured we swap in a {@link LoggingJavaMailSender} that logs the rendered email
 * instead of attempting a real send. As soon as {@code SMTP_USERNAME} is set (staging/prod), this
 * bean goes back to a real {@code JavaMailSenderImpl} and failures are surfaced exactly as before.
 */
@Configuration
@EnableConfigurationProperties(MailProperties.class)
public class MailConfig {

    @Bean
    public JavaMailSender javaMailSender(MailProperties mailProperties) {
        if (mailProperties.getUsername() == null || mailProperties.getUsername().isBlank()) {
            return new LoggingJavaMailSender();
        }

        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(mailProperties.getHost());
        if (mailProperties.getPort() != null) {
            sender.setPort(mailProperties.getPort());
        }
        sender.setUsername(mailProperties.getUsername());
        sender.setPassword(mailProperties.getPassword());
        sender.setProtocol(mailProperties.getProtocol());
        if (mailProperties.getDefaultEncoding() != null) {
            sender.setDefaultEncoding(mailProperties.getDefaultEncoding().name());
        }

        Properties javaMailProperties = new Properties();
        javaMailProperties.putAll(mailProperties.getProperties());
        sender.setJavaMailProperties(javaMailProperties);

        return sender;
    }

    /**
     * Drop-in {@link JavaMailSender} used only when no SMTP username is configured. Instead of
     * attempting a real network send (which would just fail authentication), it logs the message
     * so developers can see what would have been sent - e.g. the invite link - directly in the
     * application logs.
     */
    static class LoggingJavaMailSender extends JavaMailSenderImpl {
        private static final Logger log = LoggerFactory.getLogger(LoggingJavaMailSender.class);

        LoggingJavaMailSender() {
            log.warn("No SMTP_USERNAME configured - emails will be logged instead of sent. " +
                    "Set SMTP_HOST/SMTP_USERNAME/SMTP_PASSWORD to send real email.");
        }

        @Override
        public void send(SimpleMailMessage simpleMessage) throws MailException {
            log.info("[dev mail] to={} subject={} text={}",
                    simpleMessage.getTo(), simpleMessage.getSubject(), simpleMessage.getText());
        }

        @Override
        public void send(MimeMessagePreparator mimeMessagePreparator) throws MailException {
            send(createAndPrepareMimeMessage(mimeMessagePreparator));
        }

        @Override
        public void send(MimeMessage mimeMessage) throws MailException {
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                mimeMessage.writeTo(out);
                log.info("[dev mail] to={} subject={}\n{}",
                        String.valueOf(mimeMessage.getAllRecipients()), mimeMessage.getSubject(), out);
            } catch (Exception e) {
                log.info("[dev mail] (could not render message for logging): {}", e.getMessage());
            }
        }

        private MimeMessage createAndPrepareMimeMessage(MimeMessagePreparator preparator) throws MailException {
            try {
                MimeMessage mimeMessage = createMimeMessage();
                preparator.prepare(mimeMessage);
                return mimeMessage;
            } catch (Exception e) {
                throw new org.springframework.mail.MailPreparationException(e.getMessage(), e);
            }
        }
    }
}