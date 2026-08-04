package com.saas.platform.tenant;

import com.saas.platform.audit.Audited;
import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.account.AccountRepository;
import com.saas.platform.tenant.InvitationService.AcceptInvitationResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;

@RestController
@RequestMapping("/api/v1/invitations")
public class InvitationController {
    private final InvitationService invitationService;
    private final AccountRepository accountRepository;

    public InvitationController(InvitationService invitationService,
                                AccountRepository accountRepository) {
        this.invitationService = invitationService;
        this.accountRepository = accountRepository;
    }

    @GetMapping("/{token}")
    public ResponseEntity<InvitationResponse> validate(@PathVariable String token) {
        OrganizationInvite invite = invitationService.validateToken(token);
        boolean accountExists = accountRepository.existsByEmailIgnoreCase(invite.getEmail());
        return ResponseEntity.ok(InvitationResponse.from(invite, accountExists));
    }

    /**
     * Accessible both logged-in (principal present, "add a membership to my existing
     * account" case) and anonymous (principal null - a brand-new invitee who has never
     * registered; password is required in that case to create their Account). Either
     * way this never creates a new workspace - see InvitationService.accept.
     */
    @PostMapping("/{token}/accept")
    @Audited(action = "INVITATION_ACCEPTED", category = "WORKSPACE", entityType = "OrganizationInvite")
    public ResponseEntity<AcceptInvitationResponse> accept(@PathVariable String token,
                                                           @RequestBody(required = false) AcceptRequest request,
                                                           @AuthenticationPrincipal JwtAuthentication principal) {
        String password = request == null ? null : request.password();
        return ResponseEntity.ok(invitationService.accept(token, principal, password));
    }

    @PostMapping("/{token}/decline")
    @Audited(action = "INVITATION_DECLINED", category = "WORKSPACE", entityType = "OrganizationInvite")
    public ResponseEntity<InvitationResponse> decline(@PathVariable String token) {
        return ResponseEntity.ok(InvitationResponse.from(invitationService.decline(token), false));
    }

    public record AcceptRequest(String password) {}

    public record InvitationResponse(String workspaceName, String workspaceId, String email,
                                     String role, Instant expiresAt, String status, boolean accountExists) {
        static InvitationResponse from(OrganizationInvite invite, boolean accountExists) {
            return new InvitationResponse(invite.getTenant().getName(), invite.getTenant().getId(),
                    invite.getEmail(), invite.getRole(), invite.getExpiresAt(), invite.getStatus(), accountExists);
        }
    }
}
