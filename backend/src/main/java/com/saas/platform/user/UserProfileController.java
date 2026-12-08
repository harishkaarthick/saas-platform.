package com.saas.platform.user;

import com.saas.platform.account.Account;
import com.saas.platform.account.AccountRepository;
import com.saas.platform.account.Membership;
import com.saas.platform.account.MembershipRepository;
import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.auth.EmailVerificationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.bind.annotation.*;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@RestController
@RequestMapping("/api/v1/profile")
public class UserProfileController {
    private static final Logger log = LoggerFactory.getLogger(UserProfileController.class);
    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final MembershipRepository membershipRepository;
    private final PasswordEncoder passwordEncoder;
    private final EmailVerificationService emailVerificationService;
    private final JavaMailSender mailSender;
    private final String companyName;

    public UserProfileController(UserRepository userRepository, AccountRepository accountRepository,
                                 MembershipRepository membershipRepository, PasswordEncoder passwordEncoder,
                                 EmailVerificationService emailVerificationService,
                                 JavaMailSender mailSender,
                                 @Value("${app.company-name}") String companyName) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.membershipRepository = membershipRepository;
        this.passwordEncoder = passwordEncoder;
        this.emailVerificationService = emailVerificationService;
        this.mailSender = mailSender;
        this.companyName = companyName;
    }

    @GetMapping
    public ResponseEntity<ProfileResponse> current(@AuthenticationPrincipal JwtAuthentication principal) {
        return userRepository.findById(principal.userId()).map(ProfileResponse::from).map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    /**
     * Edits here used to touch only the tenant-scoped shadow `users` row. That's
     * semantically wrong now: email and password belong to Account, and an Account
     * can back memberships in several workspaces. Editing only the row for whichever
     * workspace happens to be selected would silently desync it from the identity
     * every other membership (and login) actually uses. So this now updates Account
     * first - the source of truth for identity - then mirrors the same fields onto
     * every shadow User row across all of this Account's memberships, so no
     * workspace-scoped view of the person goes stale.
     */
    @PatchMapping
    @Transactional
    public ResponseEntity<ProfileResponse> update(@Valid @RequestBody UpdateProfileRequest request,
                                                  @AuthenticationPrincipal JwtAuthentication principal) {
        User user = userRepository.findById(principal.userId()).orElseThrow(() -> new AccessDeniedException("Access denied"));
        if (!user.getTenant().getId().equals(principal.tenantId())) {
            throw new AccessDeniedException("Access denied");
        }

        Membership membership = membershipRepository.findByUserId(user.getId()).orElse(null);
        Account account = membership != null ? membership.getAccount()
                : accountRepository.findById(principal.accountId()).orElse(null);

        if (request.email() != null && request.email().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Email cannot be blank");
        }
        boolean changingPassword = request.newPassword() != null && !request.newPassword().isBlank();
        boolean changingEmail = request.email() != null && account != null
                && !request.email().trim().equalsIgnoreCase(account.getEmail());
        if (changingEmail && accountRepository.existsByEmailIgnoreCase(request.email().trim())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email is already in use");
        }
        if (changingPassword || changingEmail) {
            String currentHash = account != null ? account.getPasswordHash() : user.getPasswordHash();
            if (request.currentPassword() == null || !passwordEncoder.matches(request.currentPassword(), currentHash)) {
                throw new AccessDeniedException("Current password is required");
            }
        }

        if (account != null) {
            if (request.firstName() != null) account.setFirstName(request.firstName());
            if (request.lastName() != null) account.setLastName(request.lastName());
            if (changingEmail) {
                account.setEmail(request.email().trim().toLowerCase(java.util.Locale.ROOT));
                account.setEmailVerified(false);
            }
            if (changingPassword) {
                account.setPasswordHash(passwordEncoder.encode(request.newPassword()));
            }
            if (changingPassword || changingEmail) account.setCredentialVersion(account.getCredentialVersion() + 1);
            account.touch();
            account = accountRepository.save(account);
            String finalPasswordHash = account.getPasswordHash();
            String finalEmail = account.getEmail();
            List<Membership> memberships = membershipRepository.findByAccountId(account.getId());
            for (Membership m : memberships) {
                User shadowUser = m.getUser();
                if (request.firstName() != null) shadowUser.setFirstName(request.firstName());
                if (request.lastName() != null) shadowUser.setLastName(request.lastName());
                if (changingEmail) {
                    shadowUser.setEmail(finalEmail);
                    shadowUser.setEmailVerified(false);
                }
                if (changingPassword) shadowUser.setPasswordHash(finalPasswordHash);
                shadowUser.touch();
                userRepository.save(shadowUser);
            }
            if (changingEmail) emailVerificationService.sendVerification(account, null);
            if (changingPassword) sendPasswordChangedNotification(account.getEmail());
            user = userRepository.findById(user.getId()).orElseThrow(() -> new AccessDeniedException("Access denied"));
        } else {
            // No Membership/Account exists for this user yet (pre-migration edge case,
            // e.g. an admin-created row from before this dual-write existed). Fall back
            // to the old behavior rather than failing the request outright.
            if (request.firstName() != null) user.setFirstName(request.firstName());
            if (request.lastName() != null) user.setLastName(request.lastName());
            if (request.email() != null) user.setEmail(request.email().trim().toLowerCase(java.util.Locale.ROOT));
            if (changingPassword) {
                user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
            }
            user = userRepository.save(user);
        }

        return ResponseEntity.ok(ProfileResponse.from(user));
    }

    private void sendPasswordChangedNotification(String email) {
        SimpleMailMessage message = new SimpleMailMessage();
        message.setTo(email);
        message.setSubject(companyName + " password changed");
        message.setText("The password for your Nexora account was changed. If you did not make this change, " +
                "reset your password immediately and contact your workspace administrator.");
        Runnable deliver = () -> {
            try {
                mailSender.send(message);
            } catch (MailException exception) {
                // Password changes must remain committed if the mail provider is temporarily unavailable.
                log.error("Password-change notification delivery failed email={}", email, exception);
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    deliver.run();
                }
            });
        } else {
            deliver.run();
        }
    }

    public record UpdateProfileRequest(String firstName, String lastName, @Email String email,
                                       String currentPassword, @Size(min = 8) String newPassword) {}
    public record ProfileResponse(UUID id, String email, String firstName, String lastName, String role, String tenantId) {
        static ProfileResponse from(User user) {
            return new ProfileResponse(user.getId(), user.getEmail(), user.getFirstName(), user.getLastName(),
                    user.getRole().name(), user.getTenant().getId());
        }
    }
}
