package com.saas.platform.auth;

import com.saas.platform.account.Account;
import com.saas.platform.account.AccountRepository;
import com.saas.platform.account.Membership;
import com.saas.platform.account.MembershipRepository;
import com.saas.platform.tenant.Tenant;
import com.saas.platform.tenant.TenantRepository;
import com.saas.platform.user.User;
import com.saas.platform.user.UserRepository;
import com.saas.platform.user.UserRole;
import com.saas.platform.user.UserStatus;
import com.saas.platform.tenant.InvitationService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import java.time.Duration;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private static final Pattern WORKSPACE_ID_SAFE_CHARS = Pattern.compile("[^a-z0-9-]");

    private final AccountRepository accountRepository;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final PasswordEncoder passwordEncoder;
    private final RefreshSessionService refreshSessionService;
    private final InvitationService invitationService;
    private final PasswordResetService passwordResetService;
    private final EmailVerificationService emailVerificationService;
    private final AuthAbuseLimiter authAbuseLimiter;

    public AuthController(AccountRepository accountRepository,
                           MembershipRepository membershipRepository,
                           UserRepository userRepository,
                           TenantRepository tenantRepository,
                           PasswordEncoder passwordEncoder,
                           RefreshSessionService refreshSessionService,
                           InvitationService invitationService,
                           PasswordResetService passwordResetService,
                           EmailVerificationService emailVerificationService,
                           AuthAbuseLimiter authAbuseLimiter) {
        this.accountRepository = accountRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.tenantRepository = tenantRepository;
        this.passwordEncoder = passwordEncoder;
        this.refreshSessionService = refreshSessionService;
        this.invitationService = invitationService;
        this.passwordResetService = passwordResetService;
        this.emailVerificationService = emailVerificationService;
        this.authAbuseLimiter = authAbuseLimiter;
    }

    /**
     * Flow 1 of 2 ("Create Workspace"): register a brand-new Account and a brand-new
     * Workspace(Tenant) in one step, with the new Account as OWNER. This is the only
     * auth endpoint that ever creates a Tenant - "Join Workspace" (invitation accept,
     * see InvitationService.accept) never does.
     */
    @PostMapping("/register-workspace")
    @Transactional
    public ResponseEntity<SignupResponse> registerWorkspace(@Valid @RequestBody SignupRequest request) {
        authAbuseLimiter.check("signup", request.email(), 5, Duration.ofHours(1));
        String tenantId = uniqueWorkspaceId(request.workspaceSlugOrTenantId(), request.tenantName());
        String email = normalizeEmail(request.email());

        if (accountRepository.existsByEmailIgnoreCase(email)) {
            throw new IllegalArgumentException("Email already registered");
        }
        if (tenantRepository.existsById(tenantId)) {
            throw new IllegalArgumentException("Workspace id already taken");
        }

        Account account = new Account();
        account.setEmail(email);
        account.setPasswordHash(passwordEncoder.encode(request.password()));
        account.setEmailVerified(false);
        account.setFirstName(request.firstName());
        account.setLastName(request.lastName());
        account = accountRepository.save(account);

        Tenant tenant = new Tenant(tenantId, request.tenantName().trim(), "FREE");
        tenant = tenantRepository.save(tenant);

        createMembershipWithShadowUser(account, tenant, UserRole.OWNER);
        accountRepository.save(account);
        emailVerificationService.sendVerification(account, request.redirect());
        return ResponseEntity.accepted().body(new SignupResponse(account.getEmail(), true));
    }

    /** Backwards-compatible alias for the old /signup path. */
    @PostMapping("/signup")
    @Transactional
    public ResponseEntity<SignupResponse> signup(@Valid @RequestBody SignupRequest request) {
        return registerWorkspace(request);
    }

    /**
     * Login is now workspace-agnostic: it authenticates the Account by email+password
     * only, then looks at how many Memberships that Account has.
     *   0 memberships -> reject; frontend should route to "create a workspace".
     *   1 membership  -> auto-open: return a workspace-scoped token directly.
     *   2+ memberships -> return an account-only token + the membership list so the
     *                      frontend can show a workspace switcher, then call
     *                      POST /api/v1/workspaces/{tenantId}/select.
     */
    @PostMapping("/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        authAbuseLimiter.check("login", request.email(), 10, Duration.ofMinutes(15));
        Account account = accountRepository.findByEmailIgnoreCase(normalizeEmail(request.email()))
            .orElseThrow(() -> new IllegalArgumentException("Invalid credentials"));

        if (!passwordEncoder.matches(request.password(), account.getPasswordHash())) {
            throw new IllegalArgumentException("Invalid credentials");
        }
        if (!account.isEmailVerified()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Verify your email before signing in");
        }

        List<Membership> memberships = activeMemberships(account.getId());

        if (memberships.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "This account has no workspace yet - create one to continue");
        }
        if (memberships.size() == 1) {
            return sessionResponse(refreshSessionService.create(account, memberships.get(0)));
        }

        return sessionResponse(refreshSessionService.create(account, null));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(HttpServletRequest request) {
        refreshSessionService.enforceOrigin(request);
        return sessionResponse(refreshSessionService.rotate(refreshSessionService.readCookie(request)));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(HttpServletRequest request) {
        refreshSessionService.enforceOrigin(request);
        refreshSessionService.logout(refreshSessionService.readCookie(request));
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, refreshSessionService.clearCookie().toString())
                .build();
    }

    private ResponseEntity<AuthResponse> sessionResponse(RefreshSessionService.SessionTokens session) {
        AuthResponse response = session.membership() == null
                ? AuthResponse.needsWorkspaceSelection(session.accessToken(), session.account(), session.memberships())
                : AuthResponse.workspaceScoped(session.accessToken(), session.membership());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, refreshSessionService.cookie(session).toString())
                .body(response);
    }

    @PostMapping("/verify-email")
    public ResponseEntity<VerifyEmailResponse> verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        authAbuseLimiter.check("verify-email", request.token(), 10, Duration.ofMinutes(15));
        String email = emailVerificationService.verifySelfSignupToken(request.token())
                .orElseGet(() -> invitationService.verifyEmailForInvitation(request.token()));
        return ResponseEntity.ok(new VerifyEmailResponse(email, true));
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<PasswordResetMessage> resendVerification(
            @Valid @RequestBody ResendVerificationRequest request) {
        authAbuseLimiter.check("resend-verification", request.email(), 3, Duration.ofHours(1));
        emailVerificationService.requestResend(request.email());
        return ResponseEntity.accepted().body(new PasswordResetMessage(
                "If this account needs verification, instructions will be sent when eligible."));
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<PasswordResetMessage> requestPasswordReset(
            @Valid @RequestBody ForgotPasswordRequest request) {
        authAbuseLimiter.check("forgot-password", request.email(), 3, Duration.ofHours(1));
        passwordResetService.requestReset(request.email());
        return ResponseEntity.accepted().body(new PasswordResetMessage(
                "If an account exists for this email, password reset instructions will be sent."));
    }

    @PostMapping("/reset-password")
    public ResponseEntity<Void> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        authAbuseLimiter.check("reset-password", request.token(), 10, Duration.ofMinutes(15));
        passwordResetService.resetPassword(request.token(), request.password());
        return ResponseEntity.noContent().build();
    }

    /**
     * Shared by the "create workspace" flow here and the "join workspace" flow in
     * InvitationService: every Membership needs a backing users-table row so that the
     * pre-existing tenant-scoped FK graph (tickets.assignee_id, audit_logs.actor_id,
     * organization_invites.invited_by, etc.) keeps working unmodified.
     */
    public static User buildShadowUser(Account account, Tenant tenant, UserRole role) {
        User user = new User();
        user.setTenant(tenant);
        user.setEmail(account.getEmail());
        user.setPasswordHash(account.getPasswordHash());
        user.setRole(role);
        user.setStatus(UserStatus.ACTIVE);
        user.setFirstName(account.getFirstName());
        user.setLastName(account.getLastName());
        return user;
    }

    private Membership createMembershipWithShadowUser(Account account, Tenant tenant, UserRole role) {
        User shadowUser = userRepository.save(buildShadowUser(account, tenant, role));

        Membership membership = new Membership();
        membership.setAccount(account);
        membership.setTenant(tenant);
        membership.setUser(shadowUser);
        membership.setRole(role);
        return membershipRepository.save(membership);
    }

    private String normalizeTenantId(String tenantId) {
        return tenantId.trim();
    }

    private List<Membership> activeMemberships(UUID accountId) {
        return membershipRepository.findByAccountId(accountId).stream()
            .filter(membership -> "ACTIVE".equals(membership.getStatus()))
            .toList();
    }

    private String uniqueWorkspaceId(String requestedId, String tenantName) {
        String base = requestedId == null || requestedId.isBlank() ? tenantName : requestedId;
        String normalized = WORKSPACE_ID_SAFE_CHARS.matcher(base.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", "-"))
            .replaceAll("");
        if (normalized.isBlank()) {
            normalized = "workspace";
        }
        String candidate = normalized;
        int suffix = 2;
        while (tenantRepository.existsById(candidate)) {
            candidate = normalized + "-" + suffix++;
        }
        return normalizeTenantId(candidate);
    }

    private String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public record SignupRequest(
        @NotBlank String tenantName,
        @NotBlank @Email String email,
        @NotBlank @Size(min = 8) String password,
        String firstName,
        String lastName,
        String workspaceId,
        String tenantId,
        String redirect
    ) {
        public SignupRequest {
            email = email == null ? null : email.trim();
        }

        String workspaceSlugOrTenantId() {
            return workspaceId != null && !workspaceId.isBlank() ? workspaceId : tenantId;
        }
    }

    public record LoginRequest(
        @NotBlank @Email String email,
        @NotBlank String password
    ) {
        public LoginRequest {
            email = email == null ? null : email.trim();
        }
    }

    public record VerifyEmailRequest(@NotBlank String token) {}

    public record ResendVerificationRequest(@NotBlank @Email String email) {}

    public record VerifyEmailResponse(String email, boolean emailVerified) {}

    public record SignupResponse(String email, Boolean verificationRequired) {}

    public record ForgotPasswordRequest(@NotBlank @Email String email) {}

    public record ResetPasswordRequest(@NotBlank String token, @NotBlank @Size(min = 8) String password) {}

    public record PasswordResetMessage(String message) {}

    public record MembershipSummary(String workspaceId, String workspaceName, String role) {
        static MembershipSummary from(Membership m) {
            return new MembershipSummary(m.getTenant().getId(), m.getTenant().getName(), m.getRole().name());
        }
    }

        public record AuthResponse(String token, UUID accountId, UUID userId, String email, String role,
                                String selectedWorkspaceId, String selectedWorkspaceName,
                                Boolean needsWorkspaceSelection, List<MembershipSummary> workspaces) {
        static AuthResponse workspaceScoped(String token, Membership membership) {
            return new AuthResponse(token, membership.getAccount().getId(), membership.getUser().getId(),
                membership.getAccount().getEmail(), membership.getRole().name(), membership.getTenant().getId(),
                membership.getTenant().getName(), false, List.of());
        }

        static AuthResponse needsWorkspaceSelection(String token, Account account, List<Membership> memberships) {
            return new AuthResponse(token, account.getId(), null, account.getEmail(), null, null, null, true,
                memberships.stream().map(MembershipSummary::from).toList());
        }
    }
}
