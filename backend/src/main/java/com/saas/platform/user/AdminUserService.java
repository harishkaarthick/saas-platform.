package com.saas.platform.user;

import com.saas.platform.account.Account;
import com.saas.platform.account.AccountRepository;
import com.saas.platform.account.Membership;
import com.saas.platform.account.MembershipRepository;
import com.saas.platform.analytics.AnalyticsExportMapper.ExportTable;
import com.saas.platform.analytics.AnalyticsExportService;
import com.saas.platform.audit.AuditLog;
import com.saas.platform.audit.AuditLogRepository;
import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.tenant.Tenant;
import com.saas.platform.tenant.TenantRepository;
import com.saas.platform.tenant.OrganizationInvite;
import com.saas.platform.tenant.OrganizationInviteRepository;
import com.saas.platform.user.AdminUserDtos.*;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@Service
public class AdminUserService {
    private final UserRepository userRepository;
    private final TenantRepository tenantRepository;
    private final AuditLogRepository auditLogRepository;
    private final AnalyticsExportService exportService;
    private final PasswordEncoder passwordEncoder;
    private final AccountRepository accountRepository;
    private final MembershipRepository membershipRepository;
    private final OrganizationInviteRepository organizationInviteRepository;

    public AdminUserService(UserRepository userRepository, TenantRepository tenantRepository,
                            AuditLogRepository auditLogRepository, AnalyticsExportService exportService,
                            PasswordEncoder passwordEncoder, AccountRepository accountRepository,
                            MembershipRepository membershipRepository,
                            OrganizationInviteRepository organizationInviteRepository) {
        this.userRepository = userRepository;
        this.tenantRepository = tenantRepository;
        this.auditLogRepository = auditLogRepository;
        this.exportService = exportService;
        this.passwordEncoder = passwordEncoder;
        this.accountRepository = accountRepository;
        this.membershipRepository = membershipRepository;
        this.organizationInviteRepository = organizationInviteRepository;
    }

    @Transactional(readOnly = true)
    public Page<UserResponse> search(String tenantId, UserFilter filter, Pageable pageable) {
        return userRepository.findAll(toSpec(tenantId, filter), pageable).map(UserResponse::from);
    }

    @Transactional(readOnly = true)
    public UserResponse get(String tenantId, UUID id) {
        return UserResponse.from(loadTenantUser(tenantId, id));
    }

    @Transactional(readOnly = true)
    public UserDashboardResponse dashboard(String tenantId) {
        List<User> users = userRepository.findAll(toSpec(tenantId, new UserFilter(null, null, null, null, null, null, null, null, null, null)));
        Instant monthStart = LocalDate.now(ZoneOffset.UTC).withDayOfMonth(1).atStartOfDay().toInstant(ZoneOffset.UTC);
        Instant activeWindow = Instant.now().minus(30, ChronoUnit.DAYS);
        return new UserDashboardResponse(
            users.size(),
            countStatus(users, UserStatus.ACTIVE),
            countStatus(users, UserStatus.SUSPENDED),
            countStatus(users, UserStatus.PENDING_INVITATION),
            users.stream().filter(user -> user.getRole() == UserRole.ADMIN).count(),
            users.stream().filter(user -> user.getRole() == UserRole.AGENT).count(),
            users.stream().filter(user -> user.getRole() == UserRole.OWNER).count(),
            users.stream().filter(user -> user.getRole() == UserRole.SECURITY_ADMIN).count(),
            users.stream().filter(user -> user.getCreatedAt() != null && !user.getCreatedAt().isBefore(monthStart)).count(),
            users.stream().filter(user -> user.getLastLoginAt() != null && !user.getLastLoginAt().isBefore(activeWindow)).count(),
            byDay(users, User::getCreatedAt, 30),
            List.of(new ChartPoint("Active", countStatus(users, UserStatus.ACTIVE)), new ChartPoint("Inactive", users.stream().filter(user -> user.getStatus() != UserStatus.ACTIVE).count())),
            byRole(users),
            byDay(users, User::getLastLoginAt, 14),
            byMonth(users)
        );
    }

    @Transactional
    public UserResponse create(String tenantId, JwtAuthentication principal, CreateUserRequest request) {
        ensureAdmin(principal);
        if (userRepository.existsByTenantIdAndEmailIgnoreCase(tenantId, request.email())) {
            throw new IllegalArgumentException("Email already exists");
        }
        Tenant tenant = tenantRepository.findById(tenantId).orElseThrow(() -> new IllegalArgumentException("Tenant not found"));
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        String passwordHash = passwordEncoder.encode(request.password() == null || request.password().isBlank() ? UUID.randomUUID().toString() : request.password());
        UserRole role = request.role() == null ? UserRole.USER : request.role();
        enforceRoleChange(principal, null, role);

        User user = new User();
        user.setTenant(tenant);
        user.setEmail(normalizedEmail);
        user.setPasswordHash(passwordHash);
        user.setFirstName(request.firstName());
        user.setLastName(request.lastName());
        user.setUsername(request.username());
        user.setPhone(request.phone());
        user.setOrganization(request.organization());
        user.setRole(role);
        user.setStatus(request.status() == null ? UserStatus.ACTIVE : request.status());
        user.setEmailVerified(Boolean.TRUE.equals(request.emailVerified()));
        user.setMfaEnabled(Boolean.TRUE.equals(request.mfaEnabled()));
        user.setCreatedBy(principal.userId());
        if (user.getStatus() == UserStatus.PENDING_INVITATION) user.setInvitedAt(Instant.now());
        user = userRepository.save(user);

        // Admin-provisioned users bypass the invite-accept flow, so this is the only
        // place that creates them. Without also creating an Account + Membership here,
        // this person would have a tenant-scoped `users` row but no way to log in
        // through the Account-based auth flow (see AuthController/InvitationService).
        Account account = accountRepository.findByEmailIgnoreCase(normalizedEmail).orElseGet(() -> {
            Account created = new Account();
            created.setEmail(normalizedEmail);
            created.setPasswordHash(passwordHash);
            created.setFirstName(request.firstName());
            created.setLastName(request.lastName());
            created.setUsername(request.username());
            created.setPhone(request.phone());
            created.setEmailVerified(Boolean.TRUE.equals(request.emailVerified()));
            created.setMfaEnabled(Boolean.TRUE.equals(request.mfaEnabled()));
            return accountRepository.save(created);
        });
        if (!membershipRepository.existsByAccountIdAndTenantId(account.getId(), tenantId)) {
            Membership membership = new Membership();
            membership.setAccount(account);
            membership.setTenant(tenant);
            membership.setUser(user);
            membership.setRole(role);
            membership.setStatus(user.getStatus() == UserStatus.ACTIVE ? "ACTIVE" : "SUSPENDED");
            membershipRepository.save(membership);
        }

        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse update(String tenantId, UUID id, JwtAuthentication principal, UpdateUserRequest request) {
        ensureAdmin(principal);
        User user = loadTenantUser(tenantId, id);
        if (request.email() != null && !request.email().equalsIgnoreCase(user.getEmail())) {
            if (userRepository.existsByTenantIdAndEmailIgnoreCase(tenantId, request.email())) throw new IllegalArgumentException("Email already exists");
            String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
            if (accountRepository.existsByEmailIgnoreCase(normalizedEmail)) {
                throw new IllegalArgumentException("Email already exists");
            }
            user.setEmail(normalizedEmail);
            syncMembershipEmail(user, normalizedEmail);
        }
        if (request.firstName() != null) user.setFirstName(request.firstName());
        if (request.lastName() != null) user.setLastName(request.lastName());
        if (request.username() != null) user.setUsername(request.username());
        if (request.phone() != null) user.setPhone(request.phone());
        if (request.organization() != null) user.setOrganization(request.organization());
        if (request.avatarUrl() != null) user.setAvatarUrl(request.avatarUrl());
        if (request.timezone() != null) user.setTimezone(request.timezone());
        if (request.language() != null) user.setLanguage(request.language());
        if (request.theme() != null) user.setTheme(request.theme());
        if (request.notificationPreferences() != null) user.setNotificationPreferences(request.notificationPreferences());
        if (request.emailVerified() != null) user.setEmailVerified(request.emailVerified());
        if (request.mfaEnabled() != null) user.setMfaEnabled(request.mfaEnabled());
        user.touch();
        return UserResponse.from(userRepository.save(user));
    }

    @Transactional
    public UserResponse changeStatus(String tenantId, UUID id, JwtAuthentication principal, UserStatus status) {
        ensureAdmin(principal);
        User user = loadTenantUser(tenantId, id);
        enforceRoleChange(principal, user.getRole(), user.getRole());
        applyStatus(user, status);
        user = userRepository.save(user);
        syncMembershipStatus(user);
        if (status == UserStatus.DELETED) {
            revokeAcceptedInvitesForDeletedUser(user);
        }
        return UserResponse.from(user);
    }

    @Transactional
    public UserResponse changeRole(String tenantId, UUID id, JwtAuthentication principal, UserRole role) {
        ensureAdmin(principal);
        User user = loadTenantUser(tenantId, id);
        enforceRoleChange(principal, user.getRole(), role);
        user.setRole(role);
        user.touch();
        syncMembershipRole(user, role);
        return UserResponse.from(userRepository.save(user));
    }

    @Transactional
    public void delete(String tenantId, UUID id, JwtAuthentication principal) {
        ensureAdmin(principal);
        changeStatus(tenantId, id, principal, UserStatus.DELETED);
    }

    @Transactional
    public BulkResult bulk(String tenantId, JwtAuthentication principal, BulkUserRequest request) {
        ensureAdmin(principal);
        int updated = 0;
        Map<String, String> skipped = new LinkedHashMap<>();
        for (UUID id : request.userIds()) {
            try {
                User user = loadTenantUser(tenantId, id);
                switch (request.action()) {
                    case DELETE -> applyStatus(user, UserStatus.DELETED);
                    case SUSPEND -> applyStatus(user, UserStatus.SUSPENDED);
                    case ACTIVATE -> applyStatus(user, UserStatus.ACTIVE);
                    case RESET_PASSWORD -> user.setPasswordHash(passwordEncoder.encode(UUID.randomUUID().toString()));
                    case ASSIGN_ROLE -> {
                        if (request.role() == null) throw new IllegalArgumentException("Role is required");
                        enforceRoleChange(principal, user.getRole(), request.role());
                        user.setRole(request.role());
                        syncMembershipRole(user, request.role());
                    }
                    case INVITE -> {
                        user.setStatus(UserStatus.PENDING_INVITATION);
                        user.setInvitedAt(Instant.now());
                    }
                    case EXPORT -> { }
                }
                user.touch();
                userRepository.save(user);
                if (request.action() == BulkAction.RESET_PASSWORD) {
                    syncMembershipPasswordHash(user, user.getPasswordHash());
                }
        if (request.action() == BulkAction.DELETE || request.action() == BulkAction.SUSPEND || request.action() == BulkAction.ACTIVATE) {
                    syncMembershipStatus(user);
                }
                if (request.action() == BulkAction.DELETE) {
                    revokeAcceptedInvitesForDeletedUser(user);
                }
                updated++;
            } catch (RuntimeException ex) {
                skipped.put(id.toString(), ex.getMessage());
            }
        }
        return new BulkResult(request.userIds().size(), updated, skipped);
    }

    @Transactional(readOnly = true)
    public ExportedUsers export(String tenantId, UserFilter filter, String format) {
        List<UserResponse> users = search(tenantId, filter, Pageable.unpaged()).getContent();
        ExportTable table = new ExportTable("Users", List.of("Name", "Email", "Role", "Status", "Tenant", "Last Login", "Created", "Email Verified", "MFA"),
            users.stream().map(user -> List.of(
                value(user.fullName()), value(user.email()), user.role().name(), user.status().name(), value(user.tenantId()),
                value(user.lastLoginAt()), value(user.createdAt()), String.valueOf(user.emailVerified()), String.valueOf(user.mfaEnabled())
            )).toList());
        AnalyticsExportService.Format exportFormat = switch ((format == null ? "csv" : format).toLowerCase(Locale.ROOT)) {
            case "xlsx", "excel" -> AnalyticsExportService.Format.XLSX;
            case "pdf" -> AnalyticsExportService.Format.PDF;
            default -> AnalyticsExportService.Format.CSV;
        };
        return new ExportedUsers("users." + exportFormat.name().toLowerCase(Locale.ROOT), exportService.contentType(exportFormat),
            exportService.export("User Management", List.of(table), exportFormat));
    }

    @Transactional(readOnly = true)
    public List<UserActivityResponse> activity(String tenantId, UUID userId) {
        return auditLogRepository.findAll((root, query, cb) -> cb.and(
            cb.equal(root.get("tenantId"), tenantId),
            cb.or(cb.equal(root.get("entityId"), userId.toString()), cb.equal(root.get("actorId"), userId))
        )).stream().limit(50).map(log -> new UserActivityResponse(log.getAction(), log.getCategory(), log.getActorName(), log.getActorEmail(), log.getIpAddress(), log.getCreatedAt())).toList();
    }

    @Transactional(readOnly = true)
    public List<UserSessionResponse> sessions(String tenantId, UUID userId) {
        return auditLogRepository.findAll((root, query, cb) -> cb.and(
            cb.equal(root.get("tenantId"), tenantId),
            cb.equal(root.get("actorId"), userId),
            cb.like(cb.lower(root.get("action")), "%login%")
        )).stream().limit(25).map(this::sessionFrom).toList();
    }

    public List<PermissionSummary> permissionSummary() {
        return List.of(
            new PermissionSummary(UserRole.SUPER_ADMIN, List.of("All workspace and security administration"), "Full platform authority"),
            new PermissionSummary(UserRole.SECURITY_ADMIN, List.of("Audit logs", "Security settings", "Sessions", "MFA"), "Security operations"),
            new PermissionSummary(UserRole.OWNER, List.of("Billing", "Users", "Workspace settings"), "Workspace ownership"),
            new PermissionSummary(UserRole.ADMIN, List.of("Users", "Tickets", "Analytics"), "Daily administration"),
            new PermissionSummary(UserRole.AGENT, List.of("Tickets", "Customer support"), "Support operations"),
            new PermissionSummary(UserRole.USER, List.of("Own profile", "Workspace access"), "Standard access")
        );
    }

    private void applyStatus(User user, UserStatus status) {
        user.setStatus(status);
        Instant now = Instant.now();
        if (status == UserStatus.LOCKED) user.setLockedAt(now);
        if (status == UserStatus.SUSPENDED) user.setSuspendedAt(now);
        if (status == UserStatus.DELETED) user.setDeletedAt(now);
        if (status == UserStatus.PENDING_INVITATION) user.setInvitedAt(now);
        user.touch();
    }

    private void revokeAcceptedInvitesForDeletedUser(User user) {
        List<OrganizationInvite> invites = organizationInviteRepository.findByTenantIdAndEmailIgnoreCaseAndStatusIn(
                user.getTenant().getId(),
                user.getEmail(),
                List.of("ACCEPTED")
        );
        Instant now = Instant.now();
        for (OrganizationInvite invite : invites) {
            invite.setStatus("REVOKED");
            invite.setUpdatedAt(now);
        }
        organizationInviteRepository.saveAll(invites);
    }

    /**
     * Keeps Membership.role (the source of truth the auth layer now reads) aligned
     * with the shadow User.role whenever an admin changes it here. No-op for users
     * created before AdminUserService started dual-writing to Account/Membership -
     * those still won't have a Membership row and need a one-off backfill (see
     * V15__backfill_accounts_memberships.sql pattern) if this method finds none.
     */
    /**
     * Email lives on Account now (it's what login authenticates against), and a
     * Membership's shadow User is just one workspace's view of that person. Mirror
     * an admin-initiated email change onto the Account and every sibling shadow row
     * so login and every other workspace this person belongs to stay consistent.
     */
    private void syncMembershipEmail(User user, String normalizedEmail) {
        membershipRepository.findByUserId(user.getId()).ifPresent(membership -> {
            Account account = membership.getAccount();
            account.setEmail(normalizedEmail);
            account.touch();
            accountRepository.save(account);
            for (Membership sibling : membershipRepository.findByAccountId(account.getId())) {
                User siblingUser = sibling.getUser();
                if (!siblingUser.getId().equals(user.getId())) {
                    siblingUser.setEmail(normalizedEmail);
                    siblingUser.touch();
                    userRepository.save(siblingUser);
                }
            }
        });
    }

    private void syncMembershipRole(User user, UserRole role) {
        membershipRepository.findByUserId(user.getId()).ifPresent(membership -> {
            membership.setRole(role);
            membership.touch();
            membershipRepository.save(membership);
        });
    }

    private void syncMembershipStatus(User user) {
        membershipRepository.findByUserId(user.getId()).ifPresent(membership -> {
            String status = switch (user.getStatus()) {
                case DELETED -> "REMOVED";
                case SUSPENDED, LOCKED -> "SUSPENDED";
                default -> "ACTIVE";
            };
            membership.setStatus(status);
            membership.touch();
            membershipRepository.save(membership);
        });
    }

    private void syncMembershipPasswordHash(User user, String passwordHash) {
        membershipRepository.findByUserId(user.getId()).ifPresent(membership -> {
            Account account = membership.getAccount();
            account.setPasswordHash(passwordHash);
            account.setCredentialVersion(account.getCredentialVersion() + 1);
            account.touch();
            accountRepository.save(account);
            membershipRepository.findByAccountId(account.getId()).forEach(accountMembership -> {
                User shadowUser = accountMembership.getUser();
                shadowUser.setPasswordHash(passwordHash);
                shadowUser.touch();
                userRepository.save(shadowUser);
            });
        });
    }

    private User loadTenantUser(String tenantId, UUID id) {
        User user = userRepository.findById(id).orElseThrow(() -> new IllegalArgumentException("User not found"));
        if (!user.getTenant().getId().equals(tenantId)) throw new AccessDeniedException("Access denied");
        return user;
    }

    private void ensureAdmin(JwtAuthentication principal) {
        if (principal == null || (!"SUPER_ADMIN".equals(principal.role()) && !"OWNER".equals(principal.role()) && !"ADMIN".equals(principal.role()) && !"SECURITY_ADMIN".equals(principal.role()))) {
            throw new AccessDeniedException("Access denied");
        }
    }

    private void enforceRoleChange(JwtAuthentication principal, UserRole currentRole, UserRole requestedRole) {
        UserRole actorRole = UserRole.valueOf(principal.role());
        if ((currentRole == UserRole.SECURITY_ADMIN || requestedRole == UserRole.SECURITY_ADMIN) && actorRole != UserRole.SUPER_ADMIN) {
            throw new AccessDeniedException("Only SUPER_ADMIN may modify SECURITY_ADMIN");
        }
        if ((currentRole == UserRole.SUPER_ADMIN || requestedRole == UserRole.SUPER_ADMIN) && actorRole != UserRole.SUPER_ADMIN) {
            throw new AccessDeniedException("Only SUPER_ADMIN may modify SUPER_ADMIN");
        }
    }

    private Specification<User> toSpec(String tenantId, UserFilter filter) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(cb.equal(root.get("tenant").get("id"), tenantId));
            if (filter.search() != null && !filter.search().isBlank()) {
                String like = "%" + filter.search().toLowerCase(Locale.ROOT) + "%";
                predicates.add(cb.or(
                    cb.like(cb.lower(root.get("email")), like),
                    cb.like(cb.lower(root.get("firstName")), like),
                    cb.like(cb.lower(root.get("lastName")), like),
                    cb.like(cb.lower(root.get("username")), like),
                    cb.like(cb.lower(root.get("phone")), like),
                    cb.like(cb.lower(root.get("organization")), like),
                    cb.like(cb.lower(root.get("tenant").get("id")), like)
                ));
            }
            if (filter.role() != null) predicates.add(cb.equal(root.get("role"), filter.role()));
            if (filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status()));
            } else {
                predicates.add(cb.notEqual(root.get("status"), UserStatus.DELETED));
            }
            if (filter.emailVerified() != null) predicates.add(cb.equal(root.get("emailVerified"), filter.emailVerified()));
            if (filter.mfaEnabled() != null) predicates.add(cb.equal(root.get("mfaEnabled"), filter.mfaEnabled()));
            if (filter.organization() != null && !filter.organization().isBlank()) predicates.add(cb.equal(cb.lower(root.get("organization")), filter.organization().toLowerCase(Locale.ROOT)));
            if (filter.createdBy() != null) predicates.add(cb.equal(root.get("createdBy"), filter.createdBy()));
            if (filter.registrationFrom() != null) predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), filter.registrationFrom()));
            if (filter.registrationTo() != null) predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), filter.registrationTo()));
            if (filter.lastLoginFrom() != null) predicates.add(cb.greaterThanOrEqualTo(root.get("lastLoginAt"), filter.lastLoginFrom()));
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    private long countStatus(List<User> users, UserStatus status) {
        return users.stream().filter(user -> user.getStatus() == status).count();
    }

    private List<ChartPoint> byRole(List<User> users) {
        Map<UserRole, Long> counts = new EnumMap<>(UserRole.class);
        for (UserRole role : UserRole.values()) counts.put(role, users.stream().filter(user -> user.getRole() == role).count());
        return counts.entrySet().stream().map(entry -> new ChartPoint(entry.getKey().name(), entry.getValue())).toList();
    }

    private List<ChartPoint> byDay(List<User> users, java.util.function.Function<User, Instant> accessor, int days) {
        LocalDate start = LocalDate.now(ZoneOffset.UTC).minusDays(days - 1L);
        List<ChartPoint> points = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            LocalDate day = start.plusDays(i);
            long count = users.stream().map(accessor).filter(value -> value != null && LocalDate.ofInstant(value, ZoneOffset.UTC).equals(day)).count();
            points.add(new ChartPoint(day.toString(), count));
        }
        return points;
    }

    private List<ChartPoint> byMonth(List<User> users) {
        LocalDate start = LocalDate.now(ZoneOffset.UTC).minusMonths(5).withDayOfMonth(1);
        List<ChartPoint> points = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            LocalDate month = start.plusMonths(i);
            long count = users.stream().filter(user -> user.getCreatedAt() != null)
                .filter(user -> LocalDate.ofInstant(user.getCreatedAt(), ZoneOffset.UTC).withDayOfMonth(1).equals(month)).count();
            points.add(new ChartPoint(month.toString(), count));
        }
        return points;
    }

    private UserSessionResponse sessionFrom(AuditLog log) {
        return new UserSessionResponse(log.getId().toString(), value(log.getBrowser()), value(log.getOperatingSystem()),
            value(log.getIpAddress()), "Unknown", "Unknown", log.getCreatedAt(), !"FAILED".equals(log.getStatus()),
            value(log.getDeviceType()), false);
    }

    private static String value(Object value) {
        return value == null ? "" : value.toString();
    }

    public record UserFilter(String search, UserRole role, UserStatus status, Boolean emailVerified, Boolean mfaEnabled,
                             String organization, Instant registrationFrom, Instant registrationTo, Instant lastLoginFrom,
                             UUID createdBy) {}
}
