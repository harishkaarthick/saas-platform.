package com.saas.platform.integration;

import com.saas.platform.integration.WebhookService;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class WebhookSignatureTest {
    @Test
    void signsPayloadWithHmacSha256() throws Exception {
        assertThat(WebhookService.signature("The quick brown fox jumps over the lazy dog", "key"))
                .isEqualTo("f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8");
    }
}
