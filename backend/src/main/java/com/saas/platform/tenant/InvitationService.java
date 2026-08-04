package com.saas.platform.tenant;

import org.springframework.mail.SimpleMailMessage;
import com.saas.platform.account.Account;
import com.saas.platform.account.AccountRepository;
import com.saas.platform.account.Membership;
import com.saas.platform.account.MembershipRepository;
import com.saas.platform.auth.AuthController;
import com.saas.platform.auth.JwtTokenProvider;
import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.user.User;
import com.saas.platform.user.UserRepository;
import com.saas.platform.user.UserRole;
import com.saas.platform.user.UserStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.InternetAddress;
import java.io.IOException;
import java.io.InputStream;
import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class InvitationService {
    private static final Logger log = LoggerFactory.getLogger(InvitationService.class);
    private static final SecureRandom TOKEN_RANDOM = new SecureRandom();
    private static final int INVITE_TTL_DAYS = 7;

    private final OrganizationInviteRepository inviteRepository;
    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final MembershipRepository membershipRepository;
    private final PasswordEncoder passwordEncoder;
    private final JavaMailSender mailSender;
    private final JwtTokenProvider tokenProvider;
    private final String frontendUrl;
    private final String companyName;
    private final String companyAddress;
    private final String supportEmail;
    private final String mailFrom;
    private final String privacyPolicyUrl;
    private final String termsOfServiceUrl;
    private final String invitationEmailMode;
    private volatile String invitationTemplateCache;

    public InvitationService(OrganizationInviteRepository inviteRepository,
                             TenantRepository tenantRepository,
                             UserRepository userRepository,
                             AccountRepository accountRepository,
                             MembershipRepository membershipRepository,
                             PasswordEncoder passwordEncoder,
                             JavaMailSender mailSender,
                             JwtTokenProvider tokenProvider,
                             @Value("${app.frontend-url:http://localhost:3000}") String frontendUrl,
                             @Value("${app.company-name:Your Company, Inc.}") String companyName,
                             @Value("${app.company-address:}") String companyAddress,
                             @Value("${app.support-email:support@yourcompany.com}") String supportEmail,
                             @Value("${app.mail.from:${spring.mail.username:}}") String mailFrom,
                             @Value("${app.privacy-policy-url:#}") String privacyPolicyUrl,
                             @Value("${app.terms-of-service-url:#}") String termsOfServiceUrl,
                             @Value("${app.invitation-email-mode:text}") String invitationEmailMode) {
        this.inviteRepository = inviteRepository;
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.membershipRepository = membershipRepository;
        this.passwordEncoder = passwordEncoder;
        this.mailSender = mailSender;
        this.tokenProvider = tokenProvider;
        this.frontendUrl = frontendUrl;
        this.companyName = companyName;
        this.companyAddress = companyAddress;
        this.supportEmail = supportEmail;
        this.mailFrom = mailFrom;
        this.privacyPolicyUrl = privacyPolicyUrl;
        this.termsOfServiceUrl = termsOfServiceUrl;
        this.invitationEmailMode = invitationEmailMode;
    }

    @Transactional(noRollbackFor = EmailDeliveryException.class)
    public OrganizationInvite createInvite(String tenantId, String email, String role, JwtAuthentication principal) {
        String normalizedEmail = normalizeEmail(email);
        requireOwnerOrAdmin(principal);
        if (principal.email() != null && principal.email().equalsIgnoreCase(normalizedEmail)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "You cannot invite yourself");
        }
        accountRepository.findByEmailIgnoreCase(normalizedEmail).ifPresent(account -> {
            if (account.getSuspendedAt() != null || account.getLockedAt() != null) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This account cannot be invited");
            }
        });
        if (accountRepository.findByEmailIgnoreCase(normalizedEmail)
                    .map(account -> membershipRepository.existsByAccountIdAndTenantIdAndStatus(account.getId(), tenantId, "ACTIVE"))
                    .orElse(false)
                || userRepository.existsByTenantIdAndEmailIgnoreCaseAndStatusNot(tenantId, normalizedEmail, UserStatus.DELETED)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "User is already a member.");
        }
        if (inviteRepository.existsByTenantIdAndEmailIgnoreCaseAndStatus(tenantId, normalizedEmail, "PENDING")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An invitation has already been sent.");
        }

        Tenant tenant = tenantRepository.findById(tenantId).orElseThrow();
        User invitedBy = userRepository.findById(principal.userId()).orElse(null);

        OrganizationInvite invite = new OrganizationInvite();
        invite.setTenant(tenant);
        invite.setEmail(normalizedEmail);
        invite.setRole(normalizeRole(role));
        invite.setStatus("PENDING");
        invite.setInvitedBy(invitedBy);
        invite.setExpiresAt(Instant.now().plus(INVITE_TTL_DAYS, ChronoUnit.DAYS));
        invite.setUpdatedAt(Instant.now());
        String rawToken = rotateToken(invite);

        OrganizationInvite saved = inviteRepository.save(invite);
        log.info("Invitation saved tenantId={} email={} inviteId={}", tenantId, normalizedEmail, saved.getId());
        sendInviteEmail(saved, rawToken);
        log.info("Invitation created inviteId={} tenantId={} email={} role={} invitedBy={}",
                saved.getId(), tenantId, normalizedEmail, saved.getRole(), principal.email());
        return saved;
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    public OrganizationInvite validateToken(String token) {
        OrganizationInvite invite = inviteRepository.findByHashedToken(hashToken(token))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation not found"));
        assertUsable(invite);
        return invite;
    }

    /**
     * "Join Workspace" flow (Step 5b of the refactor). The actual bug fix: this never
     * creates a Tenant. Either the caller is already logged in (has an Account) and we
     * just attach a new Membership to the invited workspace, or they aren't registered
     * yet, in which case we create the Account here (using the credentials supplied
     * alongside the invite token) and then attach the Membership - still no new Tenant.
     *
     * @param principal          the logged-in caller's principal, or null if anonymous
     * @param newAccountPassword required and used only when principal is null and no
     *                           Account exists yet for the invited email
     */
    @Transactional(noRollbackFor = ResponseStatusException.class)
    public AcceptInvitationResponse accept(String token, JwtAuthentication principal, String newAccountPassword) {
        OrganizationInvite invite = inviteRepository.findWithLockByHashedToken(hashToken(token))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation not found"));
        if ("ACCEPTED".equals(invite.getStatus())) {
            Account existingAccount = resolveAccountForAcceptedInvite(invite, principal);
            Membership existingMembership = membershipRepository.findByAccountIdAndTenantId(existingAccount.getId(), invite.getTenant().getId())
                    .orElseGet(() -> {
                        log.warn("Repairing accepted invitation without membership inviteId={} accountId={} tenantId={}",
                                invite.getId(), existingAccount.getId(), invite.getTenant().getId());
                        return createMembership(invite, existingAccount);
                    });
            return responseFor(invite, existingMembership);
        }
        assertUsable(invite);

        Account account;
        if (principal != null) {
            account = accountRepository.findById(principal.accountId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account not found"));
            if (!account.getEmail().equalsIgnoreCase(invite.getEmail())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This invitation belongs to another email address");
            }
        } else {
            account = accountRepository.findByEmailIgnoreCase(invite.getEmail()).orElse(null);
            if (account == null) {
                // Email delivery/verification is represented by the public /verify-email handoff.
                // Keep the account disabled from auto-login until the verification path calls accept.
                if (newAccountPassword == null || newAccountPassword.isBlank()) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "A password is required to create an account for this invitation");
                }
                Account newAccount = new Account();
                newAccount.setEmail(normalizeEmail(invite.getEmail()));
                newAccount.setPasswordHash(passwordEncoder.encode(newAccountPassword));
                newAccount.setEmailVerified(false);
                account = accountRepository.save(newAccount);
                throw new ResponseStatusException(HttpStatus.ACCEPTED,
                        "Verify your email before this invitation can be accepted");
            } else {
                if (!account.isEmailVerified()) {
                    throw new ResponseStatusException(HttpStatus.ACCEPTED,
                            "Verify your email before this invitation can be accepted");
                }
            }
        }

        if (account.getSuspendedAt() != null || account.getLockedAt() != null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This account cannot accept invitations");
        }

        Membership membership = membershipRepository.findWithLockByAccountIdAndTenantId(account.getId(), invite.getTenant().getId())
                .orElse(null);
        if (membership != null) {
            if (!"ACTIVE".equals(membership.getStatus())) {
                membership.setStatus("ACTIVE");
                membership.setRemovedAt(null);
                membership.setJoinedAt(Instant.now());
                membership.setCreatedByInvitationId(invite.getId());
                membership.touch();
                membership = membershipRepository.save(membership);
            }
            markAccepted(invite);
            log.info("Invitation accepted idempotently inviteId={} membershipId={}", invite.getId(), membership.getId());
            return responseFor(invite, membership);
        }

        membership = createMembership(invite, account);

        markAccepted(invite);
        log.info("Invitation accepted inviteId={} tenantId={} email={}", invite.getId(), invite.getTenant().getId(), invite.getEmail());

        return responseFor(invite, membership);
    }

    @Transactional(noRollbackFor = EmailDeliveryException.class)
    public OrganizationInvite resend(OrganizationInvite invite) {
        if (!"PENDING".equals(invite.getStatus())) {
            if ("ACCEPTED".equals(invite.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Invitation already accepted");
            }
            if ("REVOKED".equals(invite.getStatus())) {
                throw new ResponseStatusException(HttpStatus.GONE, "Invitation revoked");
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only pending invitations can be resent");
        }
        if (invite.getLastSentAt() != null && invite.getLastSentAt().isAfter(Instant.now().minus(5, ChronoUnit.MINUTES))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Please wait before resending this invitation");
        }
        invite.setStatus("PENDING");
        invite.setExpiresAt(Instant.now().plus(INVITE_TTL_DAYS, ChronoUnit.DAYS));
        invite.setUpdatedAt(Instant.now());
        invite.setResendCount(invite.getResendCount() + 1);
        String rawToken = rotateToken(invite);
        OrganizationInvite saved = inviteRepository.save(invite);
        sendInviteEmail(saved, rawToken);
        log.info("Invitation resent inviteId={} tenantId={} email={} resendCount={}",
                saved.getId(), saved.getTenant().getId(), saved.getEmail(), saved.getResendCount());
        return saved;
    }

    @Transactional
    public OrganizationInvite decline(String token) {
        OrganizationInvite invite = inviteRepository.findWithLockByHashedToken(hashToken(token))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation not found"));
        assertTransition(invite, "DECLINED");
        invite.setStatus("DECLINED");
        invite.setDeclinedAt(Instant.now());
        invite.setUpdatedAt(Instant.now());
        invite.setToken(null);
        log.info("Invitation declined inviteId={} tenantId={} email={}",
                invite.getId(), invite.getTenant().getId(), invite.getEmail());
        return inviteRepository.save(invite);
    }

    @Transactional
    public OrganizationInvite revoke(OrganizationInvite invite, JwtAuthentication principal) {
        if ("ADMIN".equalsIgnoreCase(invite.getRole()) && !"OWNER".equals(principal.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only workspace owners can revoke Admin invitations");
        }
        assertTransition(invite, "REVOKED");
        invite.setStatus("REVOKED");
        invite.setRevokedAt(Instant.now());
        invite.setUpdatedAt(Instant.now());
        invite.setToken(null);
        log.info("Invitation revoked inviteId={} tenantId={} email={} actor={}",
                invite.getId(), invite.getTenant().getId(), invite.getEmail(), principal.email());
        return inviteRepository.save(invite);
    }

    public void sendInviteEmail(OrganizationInvite invite, String rawToken) {
    String inviter = invite.getInvitedBy() == null
            ? "A workspace administrator"
            : fullName(invite.getInvitedBy());

    String url = inviteUrl(rawToken);

    log.info("Invitation token generated inviteId={} email={}",
            invite.getId(), invite.getEmail());

    log.info("Frontend URL : {}", frontendUrl);
    log.info("Invite URL   : {}", url);
    log.info("Support Email: {}", supportEmail);
    log.info("Company Name : {}", companyName);
    log.info("Mail From    : {}", mailFrom);

    String text = renderInvitationText(invite, inviter, url);
    boolean sendHtml = "html".equalsIgnoreCase(invitationEmailMode);
    String html = sendHtml ? renderInvitationHtml(invite, inviter, url) : "";

    log.info("Invitation email prepared inviteId={} email={}",
            invite.getId(), invite.getEmail());

    log.info("Text Length: {}", text.length());
    log.info("Email Mode: {}", sendHtml ? "html" : "text");
    if (sendHtml) {
        log.info("HTML Length: {}", html.length());
    }
    log.info("============= GENERATED EMAIL =============");
    log.info(text);
    log.info("==========================================");

    try {
        MimeMessage mimeMessage = mailSender.createMimeMessage();

        MimeMessageHelper helper =
                new MimeMessageHelper(mimeMessage, sendHtml, StandardCharsets.UTF_8.name());

        helper.setTo(invite.getEmail());

        InternetAddress fromAddress = parseAddress(mailFrom);
        if (fromAddress != null) {
            helper.setFrom(new InternetAddress(
                    fromAddress.getAddress(),
                    companyName,
                    StandardCharsets.UTF_8.name()
            ));
        }

        InternetAddress replyTo = parseAddress(replyToAddress());
        if (replyTo != null) {
            helper.setReplyTo(replyTo.getAddress());
        }

        helper.setSubject("You've been invited to join " + invite.getTenant().getName());
        if (sendHtml) {
            helper.setText(text, html);
        } else {
            helper.setText(text, false);
        }

        log.info("Sending {} invitation email...", sendHtml ? "HTML" : "text");

        mailSender.send(mimeMessage);

        log.info("{} invitation email sent successfully inviteId={} email={}.", sendHtml ? "HTML" : "Text", invite.getId(), invite.getEmail());
    } catch (MailException |
             jakarta.mail.MessagingException |
             UnsupportedEncodingException ex) {

        log.error("Invitation email failed inviteId={} email={} reason={}",
                invite.getId(),
                invite.getEmail(),
                ex.getMessage(),
                ex);

        throw new EmailDeliveryException(
                "Failed to send invitation email to " + invite.getEmail(),
                ex
        );
    }
}

    /**
     * Loads the HTML invitation template from the classpath and substitutes the
     * {{placeholder}} tokens with values for this specific invite. The template
     * itself is cached in memory after first load since it never changes at runtime.
     */
    private String renderInvitationHtml(OrganizationInvite invite, String inviter, String url) {
        String template = loadInvitationTemplate();
        String expiresAtDate = invite.getExpiresAt() == null
                ? ""
                : DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)
                        .withZone(ZoneOffset.UTC)
                        .format(invite.getExpiresAt());

        Map<String, String> values = Map.ofEntries(
                Map.entry("workspace_name", nullToEmpty(invite.getTenant().getName())),
                Map.entry("organization_name", nullToEmpty(invite.getTenant().getName())),
                Map.entry("inviter_name", nullToEmpty(inviter)),
                Map.entry("assigned_role", nullToEmpty(invite.getRole())),
                Map.entry("invite_url", nullToEmpty(url)),
                Map.entry("expiration_days", String.valueOf(INVITE_TTL_DAYS)),
                Map.entry("expiration_date", expiresAtDate),
                Map.entry("support_email", nullToEmpty(supportEmail)),
                Map.entry("privacy_policy_url", nullToEmpty(privacyPolicyUrl)),
                Map.entry("terms_of_service_url", nullToEmpty(termsOfServiceUrl)),
                Map.entry("company_name", nullToEmpty(companyName)),
                Map.entry("company_address", nullToEmpty(companyAddress)),
                Map.entry("current_year", String.valueOf(java.time.Year.now().getValue()))
        );

        String rendered = template;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            rendered = rendered.replace("{{" + entry.getKey() + "}}", escapeHtml(entry.getValue()));
        }
        // invite_url is also used inside href="" attributes verbatim - safe here since
        // it is a URL we generated ourselves (base64 token), not free-form user input.
        return rendered;
    }

    private String renderInvitationText(OrganizationInvite invite, String inviter, String url) {
        String workspaceName = nullToEmpty(invite.getTenant().getName());
        String expiresAtDate = invite.getExpiresAt() == null
                ? "in " + INVITE_TTL_DAYS + " days"
                : DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.US)
                        .withZone(ZoneOffset.UTC)
                        .format(invite.getExpiresAt());

        return """
                You're invited to join %s

                %s invited you to join the %s workspace.

                Workspace: %s
                Role: %s
                Expires: %s

                Accept the invitation:
                %s

                If you were not expecting this invitation, you can ignore this email.
                """.formatted(
                workspaceName,
                nullToEmpty(inviter),
                workspaceName,
                workspaceName,
                nullToEmpty(invite.getRole()),
                expiresAtDate,
                url
        );
    }

    private String loadInvitationTemplate() {
        String cached = invitationTemplateCache;
        if (cached != null) {
            return cached;
        }
        try (InputStream in = new ClassPathResource("templates/workspace-invitation.html").getInputStream()) {
            String content = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            invitationTemplateCache = content;
            return content;
        } catch (IOException ex) {
            throw new IllegalStateException("Unable to load invitation email template", ex);
        }
    }

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    private String replyToAddress() {
        if (supportEmail != null && !supportEmail.isBlank() && !supportEmail.endsWith("@yourcompany.com")) {
            return supportEmail;
        }
        return mailFrom == null || mailFrom.isBlank() ? null : mailFrom;
    }

    private InternetAddress parseAddress(String address) {
        if (address == null || address.isBlank()) {
            return null;
        }
        try {
            InternetAddress internetAddress = new InternetAddress(address.trim());
            internetAddress.validate();
            return internetAddress;
        } catch (jakarta.mail.internet.AddressException ex) {
            log.warn("Ignoring invalid email address configured for invitation mail: {}", address);
            return null;
        }
    }

    private String escapeHtml(String value) {
        return value
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    public String inviteUrl(String token) {
        return frontendUrl.replaceAll("/+$", "") + "/accept-invite?token=" + token;
    }

    private void assertUsable(OrganizationInvite invite) {
        if (!"PENDING".equals(invite.getStatus())) {
            if ("DECLINED".equals(invite.getStatus())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Invitation declined");
            }
            if ("EXPIRED".equals(invite.getStatus())) {
                throw new ResponseStatusException(HttpStatus.GONE, "Invitation expired");
            }
        }
        if ("REVOKED".equals(invite.getStatus())) {
            throw new ResponseStatusException(HttpStatus.GONE, "Invitation revoked");
        }
        if ("ACCEPTED".equals(invite.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invitation already accepted");
        }
        if (isExpired(invite)) {
            invite.setStatus("EXPIRED");
            invite.setUpdatedAt(Instant.now());
            inviteRepository.save(invite);
            log.info("Invitation expired inviteId={} tenantId={} email={}", invite.getId(), invite.getTenant().getId(), invite.getEmail());
            throw new ResponseStatusException(HttpStatus.GONE, "Invitation expired");
        }
    }

    private boolean isExpired(OrganizationInvite invite) {
        return invite.getExpiresAt() != null && invite.getExpiresAt().isBefore(Instant.now());
    }

    private void assertTransition(OrganizationInvite invite, String nextStatus) {
        if (!List.of("ACCEPTED", "DECLINED", "EXPIRED", "REVOKED").contains(nextStatus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported invitation status");
        }
        if (!"PENDING".equals(invite.getStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invitation is already " + invite.getStatus().toLowerCase(Locale.ROOT));
        }
    }

    private void markAccepted(OrganizationInvite invite) {
        assertTransition(invite, "ACCEPTED");
        invite.setStatus("ACCEPTED");
        invite.setAcceptedAt(Instant.now());
        invite.setUpdatedAt(Instant.now());
        invite.setToken(null);
        inviteRepository.save(invite);
    }

    private AcceptInvitationResponse responseFor(OrganizationInvite invite, Membership membership) {
        return new AcceptInvitationResponse(true, invite.getTenant().getId(), invite.getTenant().getName(),
                invite.getRole(), tokenProvider.generateWorkspaceToken(membership), membership.getAccount().getEmail(),
                membership.getId(), membershipRepository.countByTenantIdAndStatus(invite.getTenant().getId(), "ACTIVE"));
    }

    private Membership createMembership(OrganizationInvite invite, Account account) {
        UserRole role = UserRole.valueOf(normalizeRole(invite.getRole()));
        User shadowUser = userRepository.save(AuthController.buildShadowUser(account, invite.getTenant(), role));

        Membership membership = new Membership();
        membership.setAccount(account);
        membership.setTenant(invite.getTenant());
        membership.setUser(shadowUser);
        membership.setRole(role);
        membership.setCreatedByInvitationId(invite.getId());
        membership = membershipRepository.save(membership);
        log.info("Membership created membershipId={} inviteId={} accountId={} tenantId={}",
                membership.getId(), invite.getId(), account.getId(), invite.getTenant().getId());
        return membership;
    }

    private Account resolveAccountForAcceptedInvite(OrganizationInvite invite, JwtAuthentication principal) {
        if (principal != null) {
            Account account = accountRepository.findById(principal.accountId())
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account not found"));
            if (!account.getEmail().equalsIgnoreCase(invite.getEmail())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "This invitation belongs to another email address");
            }
            return account;
        }
        return accountRepository.findByEmailIgnoreCase(invite.getEmail())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Invitation already accepted"));
    }

    private String rotateToken(OrganizationInvite invite) {
        String rawToken = generateToken();
        invite.setHashedToken(hashToken(rawToken));
        invite.setToken(null);
        invite.setPlainToken(rawToken);
        invite.setLastSentAt(Instant.now());
        return rawToken;
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        TOKEN_RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private String hashToken(String token) {
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invitation token is required");
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (java.security.NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeRole(String role) {
        if (role == null || role.isBlank()) {
            return "USER";
        }
        return UserRole.valueOf(role.trim().toUpperCase(Locale.ROOT)).name();
    }

    private void requireOwnerOrAdmin(JwtAuthentication principal) {
        if (principal == null || (!"OWNER".equals(principal.role()) && !"ADMIN".equals(principal.role()))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only workspace owners and admins can invite members");
        }
    }

    private String fullName(User user) {
        String name = (String.valueOf(user.getFirstName() == null ? "" : user.getFirstName()) + " "
                + String.valueOf(user.getLastName() == null ? "" : user.getLastName())).trim();
        return name.isBlank() ? user.getEmail() : name;
    }

    public record AcceptInvitationResponse(boolean success, String workspaceId, String workspaceName,
                                           String role, String token, String email, java.util.UUID membershipId,
                                           long activeMemberCount) {}

    /** Raised when the invitation record was saved but the notification email could not be delivered. */
    public static class EmailDeliveryException extends RuntimeException {
        public EmailDeliveryException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
