package com.saas.platform.account;

import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.auth.RefreshSessionService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static org.springframework.http.HttpStatus.FORBIDDEN;

/**
 * Step 6 of the Account/Workspace/Membership refactor: lets a logged-in Account see
 * every workspace it belongs to and exchange its account-only token for a
 * workspace-scoped one. Works whether the caller already has a workspace-scoped
 * token (switching workspaces mid-session) or only an account-only token (post-login,
 * multi-membership case).
 */
@RestController
@RequestMapping("/api/v1/workspaces")
public class WorkspaceSwitcherController {

    private final MembershipRepository membershipRepository;
    private final RefreshSessionService refreshSessionService;

    public WorkspaceSwitcherController(MembershipRepository membershipRepository, RefreshSessionService refreshSessionService) {
        this.membershipRepository = membershipRepository;
        this.refreshSessionService = refreshSessionService;
    }

    @GetMapping
    public ResponseEntity<List<WorkspaceSummary>> myWorkspaces(@AuthenticationPrincipal JwtAuthentication principal) {
        List<WorkspaceSummary> workspaces = membershipRepository.findByAccountId(principal.accountId()).stream()
            .filter(membership -> "ACTIVE".equals(membership.getStatus()))
            .map(WorkspaceSummary::from)
            .toList();
        return ResponseEntity.ok(workspaces);
    }

    @PostMapping("/{tenantId}/select")
    public ResponseEntity<SelectResponse> selectWorkspace(@PathVariable String tenantId,
                                                            @AuthenticationPrincipal JwtAuthentication principal,
                                                            HttpServletRequest request) {
        Membership membership = membershipRepository.findByAccountIdAndTenantId(principal.accountId(), tenantId)
            .filter(candidate -> "ACTIVE".equals(candidate.getStatus()))
            .orElseThrow(() -> new ResponseStatusException(FORBIDDEN, "Not a member of this workspace"));
        refreshSessionService.enforceOrigin(request);
        RefreshSessionService.SessionTokens session = refreshSessionService.switchWorkspace(
                refreshSessionService.readCookie(request), membership);
        return ResponseEntity.ok()
            .header(HttpHeaders.SET_COOKIE, refreshSessionService.cookie(session).toString())
            .body(new SelectResponse(session.accessToken(), membership.getUser().getId(),
                membership.getTenant().getId(), membership.getTenant().getName(), membership.getRole().name()));
    }

    public record WorkspaceSummary(String workspaceId, String workspaceName, String role) {
        static WorkspaceSummary from(Membership m) {
            return new WorkspaceSummary(m.getTenant().getId(), m.getTenant().getName(), m.getRole().name());
        }
    }

    public record SelectResponse(String token, UUID userId, String selectedWorkspaceId, String selectedWorkspaceName, String role) {}
}
