package com.saas.platform.auth;

import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.account.MembershipRepository;
import com.saas.platform.account.AccountRepository;
import com.saas.platform.tenant.TenantContext;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Component
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtTokenProvider tokenProvider;
    private final MembershipRepository membershipRepository;
    private final AccountRepository accountRepository;

    public JwtAuthenticationFilter(JwtTokenProvider tokenProvider, MembershipRepository membershipRepository,
                                   AccountRepository accountRepository) {
        this.tokenProvider = tokenProvider;
        this.membershipRepository = membershipRepository;
        this.accountRepository = accountRepository;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getServletPath();
        return "/api/auth/login".equals(path)
            || "/api/auth/signup".equals(path)
            || "/api/auth/register-workspace".equals(path)
            || "/api/auth/refresh".equals(path)
            || "/api/auth/logout".equals(path);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header != null && header.startsWith("Bearer ")) {
            String token = header.substring(7);
            if (tokenProvider.validateToken(token)) {
                JwtAuthentication auth;
                try {
                    auth = tokenProvider.parseToken(token);
                } catch (IllegalArgumentException e) {
                    filterChain.doFilter(request, response);
                    return;
                }
                int currentCredentialVersion = accountRepository
                        .findCredentialVersionById(auth.accountId())
                        .orElse(-1);
                if (auth.credentialVersion() != currentCredentialVersion) {
                    filterChain.doFilter(request, response);
                    return;
                }
                // Account-only tokens (issued pre workspace-selection) carry no tenantId/role -
                // they authenticate for the switcher endpoints only, with no tenant filter enabled
                // and no ROLE_ authority (workspace-scoped controllers require a role and will 403).
                if (auth.hasWorkspaceContext()) {
                    boolean activeMember = membershipRepository
                        .findByAccountIdAndTenantId(auth.accountId(), auth.selectedWorkspaceId())
                        .filter(membership -> "ACTIVE".equals(membership.getStatus()))
                        .filter(membership -> membership.getUser().getId().equals(auth.userId()))
                        .filter(membership -> membership.getRole().name().equals(auth.role()))
                        .isPresent();
                    if (!activeMember) {
                        filterChain.doFilter(request, response);
                        return;
                    }
                    TenantContext.setCurrentTenant(auth.selectedWorkspaceId());
                }
                List<SimpleGrantedAuthority> authorities = auth.role() == null
                    ? List.of()
                    : List.of(new SimpleGrantedAuthority("ROLE_" + auth.role()));
                UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(auth, null, authorities);
                SecurityContextHolder.getContext().setAuthentication(authentication);
            }
        }
        filterChain.doFilter(request, response);
    }
}
