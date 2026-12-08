package com.saas.platform.tenant;

import com.saas.platform.audit.Audited;
import com.saas.platform.account.Membership;
import com.saas.platform.account.MembershipRepository;
import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.billing.Subscription;
import com.saas.platform.billing.SubscriptionRepository;
import com.saas.platform.user.UserRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/organization")
public class OrganizationController {
    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final MembershipRepository membershipRepository;
    private final OrganizationInviteRepository inviteRepository;
    private final InvitationService invitationService;
    private final SubscriptionRepository subscriptionRepository;

    public OrganizationController(TenantRepository tenantRepository, UserRepository userRepository,
                                   MembershipRepository membershipRepository,
                                   OrganizationInviteRepository inviteRepository, InvitationService invitationService,
                                   SubscriptionRepository subscriptionRepository) {
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.membershipRepository = membershipRepository;
        this.inviteRepository = inviteRepository;
        this.invitationService = invitationService;
        this.subscriptionRepository = subscriptionRepository;
    }

    @GetMapping
    public ResponseEntity<OrganizationResponse> current(@AuthenticationPrincipal JwtAuthentication principal) {
        return tenantRepository.findById(principal.tenantId())
                .map(tenant -> ResponseEntity.ok(toResponse(tenant)))
                .orElseGet(() -> ResponseEntity.<OrganizationResponse>notFound().build());
    }

    @PatchMapping
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('OWNER', 'ADMIN')")
    public ResponseEntity<OrganizationResponse> update(@Valid @RequestBody UpdateOrganizationRequest request,
                                                       @AuthenticationPrincipal JwtAuthentication principal) {
        return tenantRepository.findById(principal.tenantId()).map(tenant -> {
            if (request.name() != null) tenant.setName(request.name());
            if (request.plan() != null) tenant.setPlan(request.plan());
            if (request.billingEmail() != null) tenant.setBillingEmail(request.billingEmail());
            if (request.settings() != null) tenant.setSettings(request.settings());
            tenant.setUpdatedAt(Instant.now());
            return ResponseEntity.ok(toResponse(tenantRepository.save(tenant)));
        }).orElseGet(() -> ResponseEntity.<OrganizationResponse>notFound().build());
    }

    @GetMapping("/members")
    public ResponseEntity<List<MemberResponse>> members(@AuthenticationPrincipal JwtAuthentication principal) {
        return ResponseEntity.ok(membershipRepository.findByTenantIdAndStatus(principal.tenantId(), "ACTIVE")
                .stream().map(MemberResponse::from).toList());
    }

    @GetMapping("/invites")
    public ResponseEntity<List<InviteResponse>> invites(@AuthenticationPrincipal JwtAuthentication principal) {
        return ResponseEntity.ok(inviteRepository.findByTenantId(principal.tenantId())
                .stream().map(InviteResponse::from).toList());
    }

    @PostMapping("/invites")
    @Transactional
    @Audited(action = "MEMBER_INVITED", category = "WORKSPACE", entityType = "OrganizationInvite")
    public ResponseEntity<InviteResponse> createInvite(@Valid @RequestBody CreateInviteRequest request,
                                                        @AuthenticationPrincipal JwtAuthentication principal) {
        OrganizationInvite saved = invitationService.createInvite(principal.tenantId(), request.email(), request.role(), principal);
        return ResponseEntity.status(HttpStatus.CREATED).body(InviteResponse.from(saved));
    }

    @DeleteMapping("/invites/{id}")
    @Transactional
    public ResponseEntity<Void> revokeInvite(@PathVariable UUID id, @AuthenticationPrincipal JwtAuthentication principal) {
        OrganizationInvite invite = inviteRepository.findById(id)
                .filter(candidate -> candidate.getTenant().getId().equals(principal.tenantId()))
                .orElse(null);
        if (invite == null) {
            return ResponseEntity.notFound().build();
        }
        invitationService.revoke(invite, principal);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/invites/{id}/resend")
    @Transactional
    @Audited(action = "INVITATION_RESENT", category = "WORKSPACE", entityType = "OrganizationInvite")
    public ResponseEntity<InviteResponse> resendInvite(@PathVariable UUID id, @AuthenticationPrincipal JwtAuthentication principal) {
        OrganizationInvite invite = inviteRepository.findById(id)
                .filter(candidate -> candidate.getTenant().getId().equals(principal.tenantId()))
                .orElse(null);
        if (invite == null) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok(InviteResponse.from(invitationService.resend(invite)));
    }

    /**
     * Danger Zone: deactivates the current tenant. Requires the caller to be
     * OWNER and to type the exact workspace name as a confirmation, mirroring
     * how GitHub/Vercel-style "type the repo name to confirm" deletions work.
     * This is a soft-delete (status flag) rather than a hard row delete, so
     * data is recoverable and nothing referencing tenant_id needs cascading
     * deletes wired up.
     */
    @DeleteMapping
    @Audited(action = "WORKSPACE_DEACTIVATED", category = "WORKSPACE", entityType = "Tenant")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('OWNER')")
    public ResponseEntity<OrganizationResponse> deactivate(@Valid @RequestBody DeactivateRequest request,
                                                            @AuthenticationPrincipal JwtAuthentication principal) {
        return tenantRepository.findById(principal.tenantId()).map(tenant -> {
            if (!tenant.getName().equals(request.confirmationName())) {
                return ResponseEntity.badRequest().<OrganizationResponse>build();
            }
            tenant.setStatus("DEACTIVATED");
            tenant.setUpdatedAt(Instant.now());
            return ResponseEntity.ok(toResponse(tenantRepository.save(tenant)));
        }).orElseGet(() -> ResponseEntity.<OrganizationResponse>notFound().build());
    }

    public record DeactivateRequest(@jakarta.validation.constraints.NotBlank String confirmationName) {}

    public record CreateInviteRequest(@NotBlank @Email String email, String role) {}
    public record InviteResponse(UUID id, String email, String role, String status, Instant createdAt,
                                 Instant expiresAt, Instant acceptedAt, String invitationUrl) {
        static InviteResponse from(OrganizationInvite invite) {
            String token = invite.getPlainToken();
            String invitationUrl = "PENDING".equals(invite.getStatus()) && token != null
                    ? "/accept-invite?token=" + token
                    : null;
            return new InviteResponse(invite.getId(), invite.getEmail(), invite.getRole(), invite.getStatus(),
                    invite.getCreatedAt(), invite.getExpiresAt(), invite.getAcceptedAt(), invitationUrl);
        }
    }


    public record UpdateOrganizationRequest(String name, String plan, @Email String billingEmail, String settings) {}
    public record OrganizationResponse(String id, String name, String plan, String billingEmail, String settings, String status, Instant createdAt, Instant updatedAt) {
        static OrganizationResponse from(Tenant tenant, String plan) {
            return new OrganizationResponse(tenant.getId(), tenant.getName(), plan, tenant.getBillingEmail(),
                    tenant.getSettings(), tenant.getStatus(), tenant.getCreatedAt(), tenant.getUpdatedAt());
        }
    }

    private OrganizationResponse toResponse(Tenant tenant) {
        String plan = subscriptionRepository.findByTenantId(tenant.getId())
                .filter(subscription -> subscription.getStatus() != com.saas.platform.billing.SubscriptionStatus.EXPIRED)
                .map(Subscription::getPlan)
                .orElse("FREE");
        return OrganizationResponse.from(tenant, plan);
    }
    public record MemberResponse(UUID id, String email, String firstName, String lastName, String role, Instant createdAt) {
        static MemberResponse from(Membership membership) {
            return new MemberResponse(membership.getId(), membership.getAccount().getEmail(),
                    membership.getAccount().getFirstName(), membership.getAccount().getLastName(),
                    membership.getRole().name(), membership.getJoinedAt());
        }
    }
}
