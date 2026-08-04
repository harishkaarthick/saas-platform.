package com.saas.platform.user;

import com.saas.platform.account.Account;
import com.saas.platform.account.AccountRepository;
import com.saas.platform.account.Membership;
import com.saas.platform.account.MembershipRepository;
import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/profile")
public class UserProfileController {
    private final UserRepository userRepository;
    private final AccountRepository accountRepository;
    private final MembershipRepository membershipRepository;
    private final PasswordEncoder passwordEncoder;

    public UserProfileController(UserRepository userRepository, AccountRepository accountRepository,
                                 MembershipRepository membershipRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.accountRepository = accountRepository;
        this.membershipRepository = membershipRepository;
        this.passwordEncoder = passwordEncoder;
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
    public ResponseEntity<ProfileResponse> update(@Valid @RequestBody UpdateProfileRequest request,
                                                  @AuthenticationPrincipal JwtAuthentication principal) {
        User user = userRepository.findById(principal.userId()).orElseThrow(() -> new AccessDeniedException("Access denied"));
        if (!user.getTenant().getId().equals(principal.tenantId())) {
            throw new AccessDeniedException("Access denied");
        }

        Membership membership = membershipRepository.findByUserId(user.getId()).orElse(null);
        Account account = membership != null ? membership.getAccount()
                : accountRepository.findById(principal.accountId()).orElse(null);

        if (request.newPassword() != null && !request.newPassword().isBlank()) {
            String currentHash = account != null ? account.getPasswordHash() : user.getPasswordHash();
            if (request.currentPassword() == null || !passwordEncoder.matches(request.currentPassword(), currentHash)) {
                throw new AccessDeniedException("Current password is required");
            }
        }

        if (account != null) {
            if (request.firstName() != null) account.setFirstName(request.firstName());
            if (request.lastName() != null) account.setLastName(request.lastName());
            if (request.email() != null) account.setEmail(request.email());
            if (request.newPassword() != null && !request.newPassword().isBlank()) {
                account.setPasswordHash(passwordEncoder.encode(request.newPassword()));
            }
            account.touch();
            account = accountRepository.save(account);
            String finalPasswordHash = account.getPasswordHash();
            String finalEmail = account.getEmail();
            List<Membership> memberships = membershipRepository.findByAccountId(account.getId());
            for (Membership m : memberships) {
                User shadowUser = m.getUser();
                if (request.firstName() != null) shadowUser.setFirstName(request.firstName());
                if (request.lastName() != null) shadowUser.setLastName(request.lastName());
                if (request.email() != null) shadowUser.setEmail(finalEmail);
                if (request.newPassword() != null && !request.newPassword().isBlank()) shadowUser.setPasswordHash(finalPasswordHash);
                shadowUser.touch();
                userRepository.save(shadowUser);
            }
            user = userRepository.findById(user.getId()).orElseThrow(() -> new AccessDeniedException("Access denied"));
        } else {
            // No Membership/Account exists for this user yet (pre-migration edge case,
            // e.g. an admin-created row from before this dual-write existed). Fall back
            // to the old behavior rather than failing the request outright.
            if (request.firstName() != null) user.setFirstName(request.firstName());
            if (request.lastName() != null) user.setLastName(request.lastName());
            if (request.email() != null) user.setEmail(request.email());
            if (request.newPassword() != null && !request.newPassword().isBlank()) {
                user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
            }
            user = userRepository.save(user);
        }

        return ResponseEntity.ok(ProfileResponse.from(user));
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
