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
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private static final Pattern WORKSPACE_ID_SAFE_CHARS = Pattern.compile("[^a-z0-9-]");

    private final AccountRepository accountRepository;
    private final MembershipRepository membershipRepository;
    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider tokenProvider;

    public AuthController(AccountRepository accountRepository,
                           MembershipRepository membershipRepository,
                           UserRepository userRepository,
                           TenantRepository tenantRepository,
                           PasswordEncoder passwordEncoder,
                           JwtTokenProvider tokenProvider) {
        this.accountRepository = accountRepository;
        this.membershipRepository = membershipRepository;
        this.userRepository = userRepository;
        this.tenantRepository = tenantRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenProvider = tokenProvider;
    }

    /**
     * Flow 1 of 2 ("Create Workspace"): register a brand-new Account and a brand-new
     * Workspace(Tenant) in one step, with the new Account as OWNER. This is the only
     * auth endpoint that ever creates a Tenant - "Join Workspace" (invitation accept,
     * see InvitationService.accept) never does.
     */
    @PostMapping("/register-workspace")
    @Transactional
    public ResponseEntity<AuthResponse> registerWorkspace(@Valid @RequestBody SignupRequest request) {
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
        account.setFirstName(request.firstName());
        account.setLastName(request.lastName());
        account = accountRepository.save(account);

        Tenant tenant = new Tenant(tenantId, request.tenantName().trim(), "STARTER");
        tenant = tenantRepository.save(tenant);

        Membership membership = createMembershipWithShadowUser(account, tenant, UserRole.OWNER);

        String token = tokenProvider.generateWorkspaceToken(membership);
        return ResponseEntity.ok(AuthResponse.workspaceScoped(token, membership));
    }

    /** Backwards-compatible alias for the old /signup path. */
    @PostMapping("/signup")
    @Transactional
    public ResponseEntity<AuthResponse> signup(@Valid @RequestBody SignupRequest request) {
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
        Account account = accountRepository.findByEmailIgnoreCase(normalizeEmail(request.email()))
            .orElseThrow(() -> new IllegalArgumentException("Invalid credentials"));

        if (!passwordEncoder.matches(request.password(), account.getPasswordHash())) {
            throw new IllegalArgumentException("Invalid credentials");
        }

        List<Membership> memberships = activeMemberships(account.getId());

        if (memberships.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                "This account has no workspace yet - create one to continue");
        }
        if (memberships.size() == 1) {
            String token = tokenProvider.generateWorkspaceToken(memberships.get(0));
            return ResponseEntity.ok(AuthResponse.workspaceScoped(token, memberships.get(0)));
        }

        String token = tokenProvider.generateAccountToken(account);
        return ResponseEntity.ok(AuthResponse.needsWorkspaceSelection(token, account, memberships));
    }

    @PostMapping("/refresh")
    public ResponseEntity<AuthResponse> refresh(@AuthenticationPrincipal JwtTokenProvider.JwtAuthentication principal) {
        Account account = accountRepository.findById(principal.accountId())
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Account not found"));

        if (principal.hasWorkspaceContext()) {
            Membership membership = membershipRepository
                .findByAccountIdAndTenantId(principal.accountId(), principal.selectedWorkspaceId())
                .filter(candidate -> "ACTIVE".equals(candidate.getStatus()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN, "Workspace membership is no longer active"));
            return ResponseEntity.ok(AuthResponse.workspaceScoped(tokenProvider.generateWorkspaceToken(membership), membership));
        }

        List<Membership> memberships = activeMemberships(account.getId());
        return ResponseEntity.ok(AuthResponse.needsWorkspaceSelection(tokenProvider.generateAccountToken(account), account, memberships));
    }

    @PostMapping("/verify-email")
    @Transactional
    public ResponseEntity<VerifyEmailResponse> verifyEmail(@Valid @RequestBody VerifyEmailRequest request) {
        Account account = accountRepository.findByEmailIgnoreCase(normalizeEmail(request.email()))
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Account not found"));
        account.setEmailVerified(true);
        accountRepository.save(account);
        return ResponseEntity.ok(new VerifyEmailResponse(account.getEmail(), account.isEmailVerified()));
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
        String tenantId
    ) {
        String workspaceSlugOrTenantId() {
            return workspaceId != null && !workspaceId.isBlank() ? workspaceId : tenantId;
        }
    }

    public record LoginRequest(
        @NotBlank @Email String email,
        @NotBlank String password
    ) {}

    public record VerifyEmailRequest(@NotBlank @Email String email) {}

    public record VerifyEmailResponse(String email, boolean emailVerified) {}

    public record MembershipSummary(String workspaceId, String workspaceName, String role) {
        static MembershipSummary from(Membership m) {
            return new MembershipSummary(m.getTenant().getId(), m.getTenant().getName(), m.getRole().name());
        }
    }

    public record AuthResponse(String token, UUID accountId, UUID userId, String email, String role,
                                String selectedWorkspaceId, String selectedWorkspaceName,
                                boolean needsWorkspaceSelection, List<MembershipSummary> workspaces) {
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
