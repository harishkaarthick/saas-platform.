package com.saas.platform.billing;

import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.user.UserRole;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Part 5 - Billing Authorization.
 * Only the workspace OWNER may perform billing-mutating or billing-reading actions
 * (upgrade/downgrade/cancel/resume/invoices/payment methods/portal/checkout).
 * Every other role, including platform admins, gets 403 because billing is a
 * workspace-owner financial action.
 */
@Service
public class BillingAuthorizationService {

    public void requireOwner(JwtAuthentication principal) {
        if (principal == null || principal.role() == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Billing actions require workspace owner privileges");
        }
        String role = principal.role();
        if (!UserRole.OWNER.name().equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the workspace owner can manage billing");
        }
    }
}
