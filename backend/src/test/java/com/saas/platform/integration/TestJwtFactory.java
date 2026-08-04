package com.saas.platform.integration;

import com.saas.platform.account.Membership;
import com.saas.platform.auth.JwtTokenProvider;
import org.springframework.stereotype.Component;

@Component
public class TestJwtFactory {
    private final JwtTokenProvider tokenProvider;

    public TestJwtFactory(JwtTokenProvider tokenProvider) {
        this.tokenProvider = tokenProvider;
    }

    public String workspaceToken(Membership membership) {
        return tokenProvider.generateWorkspaceToken(membership);
    }
}
