package com.saas.platform.tenant;

import com.saas.platform.account.Membership;
import com.saas.platform.account.MembershipRepository;
import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.user.UserRole;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
public class WorkspaceInvitationController {
    private final OrganizationInviteRepository inviteRepository;
    private final InvitationService invitationService;
    private final MembershipRepository membershipRepository;

    public WorkspaceInvitationController(OrganizationInviteRepository inviteRepository,
                                         InvitationService invitationService,
                                         MembershipRepository membershipRepository) {
        this.inviteRepository = inviteRepository;
        this.invitationService = invitationService;
        this.membershipRepository = membershipRepository;
    }

    @PostMapping("/workspaces/{id}/invitations")
    public ResponseEntity<InvitationDto> create(@PathVariable String id,
                                                @Valid @RequestBody CreateInvitationRequest request,
                                                @AuthenticationPrincipal JwtAuthentication principal) {
        requireSameWorkspace(id, principal);
        OrganizationInvite invite = invitationService.createInvite(id, request.email(), request.role(), principal);
        return ResponseEntity.status(HttpStatus.CREATED).body(InvitationDto.from(invite));
    }

    @GetMapping("/workspaces/{id}/invitations")
    public ResponseEntity<List<InvitationDto>> list(@PathVariable String id,
                                                    @RequestParam(required = false) String status,
                                                    @RequestParam(required = false) String search,
                                                    @AuthenticationPrincipal JwtAuthentication principal) {
        requireSameWorkspace(id, principal);
        String normalizedStatus = status == null ? null : status.trim().toUpperCase();
        String normalizedSearch = search == null ? "" : search.trim().toLowerCase();
        return ResponseEntity.ok(inviteRepository.findByTenantId(id).stream()
                .filter(invite -> normalizedStatus == null || invite.getStatus().equalsIgnoreCase(normalizedStatus))
                .filter(invite -> normalizedSearch.isBlank() || invite.getEmail().toLowerCase().contains(normalizedSearch))
                .map(InvitationDto::from)
                .toList());
    }

    @PostMapping("/invitations/{id}/resend")
    public ResponseEntity<InvitationDto> resend(@PathVariable UUID id,
                                                @AuthenticationPrincipal JwtAuthentication principal) {
        OrganizationInvite invite = invitationInCurrentWorkspace(id, principal);
        return ResponseEntity.ok(InvitationDto.from(invitationService.resend(invite)));
    }

    @PostMapping("/invitations/{id}/revoke")
    public ResponseEntity<InvitationDto> revoke(@PathVariable UUID id,
                                                @AuthenticationPrincipal JwtAuthentication principal) {
        OrganizationInvite invite = invitationInCurrentWorkspace(id, principal);
        return ResponseEntity.ok(InvitationDto.from(invitationService.revoke(invite, principal)));
    }

    @GetMapping("/workspaces/{id}/members")
    public ResponseEntity<List<MemberDto>> members(@PathVariable String id,
                                                   @AuthenticationPrincipal JwtAuthentication principal) {
        requireSameWorkspace(id, principal);
        return ResponseEntity.ok(membershipRepository.findByTenantIdAndStatus(id, "ACTIVE").stream()
                .map(MemberDto::from)
                .toList());
    }

    @GetMapping("/workspaces/{id}/members/count")
    public ResponseEntity<MemberCountDto> memberCount(@PathVariable String id,
                                                      @AuthenticationPrincipal JwtAuthentication principal) {
        requireSameWorkspace(id, principal);
        return ResponseEntity.ok(new MemberCountDto(membershipRepository.countByTenantIdAndStatus(id, "ACTIVE")));
    }

    @DeleteMapping("/members/{membershipId}")
    public ResponseEntity<Void> removeMember(@PathVariable UUID membershipId,
                                             @AuthenticationPrincipal JwtAuthentication principal) {
        Membership membership = membershipRepository.findById(membershipId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Membership not found"));
        requireSameWorkspace(membership.getTenant().getId(), principal);
        membership.setStatus("REMOVED");
        membership.setRemovedAt(Instant.now());
        membership.touch();
        membershipRepository.save(membership);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/members/{membershipId}/role")
    public ResponseEntity<MemberDto> updateRole(@PathVariable UUID membershipId,
                                                @Valid @RequestBody UpdateRoleRequest request,
                                                @AuthenticationPrincipal JwtAuthentication principal) {
        Membership membership = membershipRepository.findById(membershipId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Membership not found"));
        requireSameWorkspace(membership.getTenant().getId(), principal);
        membership.setRole(UserRole.valueOf(request.role().trim().toUpperCase()));
        membership.touch();
        return ResponseEntity.ok(MemberDto.from(membershipRepository.save(membership)));
    }

    private OrganizationInvite invitationInCurrentWorkspace(UUID id, JwtAuthentication principal) {
        OrganizationInvite invite = inviteRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invitation not found"));
        requireSameWorkspace(invite.getTenant().getId(), principal);
        return invite;
    }

    private void requireSameWorkspace(String workspaceId, JwtAuthentication principal) {
        if (principal == null || !workspaceId.equals(principal.tenantId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Wrong workspace");
        }
        if (!"OWNER".equals(principal.role()) && !"ADMIN".equals(principal.role())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only workspace owners and admins can manage invitations");
        }
    }

    public record CreateInvitationRequest(@NotBlank @Email String email, String role) {}
    public record UpdateRoleRequest(@NotBlank String role) {}
    public record InvitationDto(UUID id, String email, String role, String status, Instant createdAt,
                                Instant expiresAt, Instant acceptedAt, Instant revokedAt, Instant declinedAt,
                                Instant lastSentAt, int resendCount) {
        static InvitationDto from(OrganizationInvite invite) {
            return new InvitationDto(invite.getId(), invite.getEmail(), invite.getRole(), invite.getStatus(),
                    invite.getCreatedAt(), invite.getExpiresAt(), invite.getAcceptedAt(), invite.getRevokedAt(),
                    invite.getDeclinedAt(), invite.getLastSentAt(), invite.getResendCount());
        }
    }
    public record MemberDto(UUID id, String email, String role, String status, Instant joinedAt) {
        static MemberDto from(Membership membership) {
            return new MemberDto(membership.getId(), membership.getAccount().getEmail(), membership.getRole().name(),
                    membership.getStatus(), membership.getJoinedAt());
        }
    }
    public record MemberCountDto(long activeMembers) {}
}
