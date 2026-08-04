package com.saas.platform.config;

import com.saas.platform.tenant.TenantContext;
import jakarta.persistence.EntityManager;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.hibernate.Session;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Enables the Hibernate {@code tenantFilter} (see {@code @FilterDef}/{@code @Filter}
 * on Ticket, AiJob, ApiKey, Attachment, AuditLog, OutboxEvent) for the duration of a
 * request, scoped to whatever tenant id is already present in {@link TenantContext}.
 *
 * This filter is deliberately "dumb": it never reads a tenant id from a header, query
 * param, or request body. By the time it runs, TenantContext has already been set
 * either by JwtAuthenticationFilter (from the tenantId claim of a cryptographically
 * verified JWT) or by ApiKeyAuthenticationFilter (from a server-side lookup of a
 * validated API key record). This filter is registered via
 * HttpSecurity#addFilterAfter(...) immediately after those filters in each security
 * chain, so it always runs after authentication has already resolved (or failed to
 * resolve) a tenant id.
 *
 * Fails closed: if the request is authenticated but no tenant id could be resolved,
 * the request is rejected with 403 rather than allowed to run unfiltered.
 *
 * This is NOT registered as a Spring bean / @Component - it is intentionally
 * instantiated directly inside SecurityConfig and wired into the filter chains
 * explicitly, so it can never accidentally be auto-registered by Spring Boot as a
 * blanket servlet filter that runs before authentication (which was the bug in the
 * old TenantIsolationFilter it replaces).
 */
public class TenantFilterActivationFilter extends OncePerRequestFilter {

    private static final String FILTER_NAME = "tenantFilter";
    private static final String FILTER_PARAM = "tenantId";

    private final EntityManager entityManager;

    public TenantFilterActivationFilter(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                     HttpServletResponse response,
                                     FilterChain filterChain) throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean authenticated = authentication != null && authentication.isAuthenticated();
        String tenantId = TenantContext.getCurrentTenant();

        // The workspace-switcher endpoints are the one place an authenticated request is
        // legitimately tenant-less: an account-only token (pre workspace-selection, or an
        // account with 2+ memberships) is only good for listing/selecting a workspace, and
        // has no tenantId claim by design. Everything else still fails closed below.
        if (request.getRequestURI().startsWith("/api/v1/workspaces")) {
            filterChain.doFilter(request, response);
            return;
        }

        if (authenticated && (tenantId == null || tenantId.isBlank())) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"No tenant associated with this credential\"}");
            return;
        }

        Session session = entityManager.unwrap(Session.class);
        boolean filterEnabled = false;
        try {
            if (tenantId != null && !tenantId.isBlank()) {
                session.enableFilter(FILTER_NAME).setParameter(FILTER_PARAM, tenantId);
                filterEnabled = true;
            }
            filterChain.doFilter(request, response);
        } finally {
            if (filterEnabled) {
                session.disableFilter(FILTER_NAME);
            }
            TenantContext.clear();
        }
    }
}
