package com.saas.platform.billing;

import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;

/** Fails startup when a staging environment opts into test-only Stripe credentials but has a live or missing key. */
@Configuration
public class StagingStripeModeGuard {
    private final boolean testModeOnly;
    private final String secretKey;
    private final String webhookSecret;

    public StagingStripeModeGuard(
            @Value("${NEXORA_BILLING_TEST_MODE_ONLY:false}") boolean testModeOnly,
            @Value("${STRIPE_SECRET_KEY:}") String secretKey,
            @Value("${STRIPE_WEBHOOK_SECRET:}") String webhookSecret) {
        this.testModeOnly = testModeOnly;
        this.secretKey = secretKey;
        this.webhookSecret = webhookSecret;
    }

    @PostConstruct
    void validateConfiguration() {
        if (!testModeOnly) return;
        if (secretKey == null || !secretKey.startsWith("sk_test_")) {
            throw new IllegalStateException("Staging requires a Stripe test-mode secret key (sk_test_)");
        }
        if (webhookSecret == null || webhookSecret.isBlank()) {
            throw new IllegalStateException("Staging requires the Stripe test-mode webhook signing secret");
        }
    }
}
