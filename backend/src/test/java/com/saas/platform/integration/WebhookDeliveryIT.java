package com.saas.platform.integration;

import com.saas.platform.AbstractIntegrationTest;
import com.saas.platform.integration.WebhookService.EndpointRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebhookDeliveryIT extends AbstractIntegrationTest {
    @Autowired WebhookService webhooks;

    @Test
    void failedRequestIsRetriedAndEndpointsStayTenantScoped() {
        testDataFactory.owner("webhook-tenant-a");
        testDataFactory.owner("webhook-tenant-b");
        EndpointRequest request = new EndpointRequest("Local sink", "http://127.0.0.1:1/hook", List.of("ticket.created"), true);
        WebhookService.Created created = webhooks.create("webhook-tenant-a", request);
        webhooks.test("webhook-tenant-a", created.id());
        org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(4)).untilAsserted(webhooks::deliverDue);
        webhooks.deliverDue();

        assertThat(webhooks.deliveries("webhook-tenant-a", 10)).singleElement()
                .satisfies(delivery -> {
                    assertThat(delivery.status()).isEqualTo("RETRY");
                    assertThat(delivery.attemptCount()).isEqualTo(1);
                });
        assertThat(webhooks.list("webhook-tenant-b")).isEmpty();
        assertThatThrownBy(() -> webhooks.delete("webhook-tenant-b", created.id()))
                .isInstanceOf(java.util.NoSuchElementException.class);
    }
}
