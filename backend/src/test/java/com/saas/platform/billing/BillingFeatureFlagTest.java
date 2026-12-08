package com.saas.platform.billing;

import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BillingFeatureFlagTest {

    @Test
    void disabledBillingReturnsServiceUnavailableAfterOwnerAuthorization() {
        BillingController controller = new BillingController(false, "", null, null, null, null,
                new BillingAuthorizationService(), null, null, null);
        JwtAuthentication owner = new JwtAuthentication(null, null, "workspace", "owner@example.invalid", "OWNER");

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> controller.getSubscription(owner));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, exception.getStatusCode());
        assertEquals("Billing is temporarily unavailable in this demo", exception.getReason());
    }

    @Test
    void disabledBillingDoesNotBypassOwnerAuthorization() {
        BillingController controller = new BillingController(false, "", null, null, null, null,
                new BillingAuthorizationService(), null, null, null);
        JwtAuthentication member = new JwtAuthentication(null, null, "workspace", "member@example.invalid", "MEMBER");

        ResponseStatusException exception = assertThrows(ResponseStatusException.class,
                () -> controller.getSubscription(member));

        assertEquals(HttpStatus.FORBIDDEN, exception.getStatusCode());
    }

    @Test
    void disabledBillingRejectsWebhookBeforeProcessing() {
        PlatformTransactionManager transactionManager = new PlatformTransactionManager() {
            @Override
            public TransactionStatus getTransaction(TransactionDefinition definition) {
                throw new AssertionError("Disabled webhook must not start a transaction");
            }

            @Override
            public void commit(TransactionStatus status) {
                throw new AssertionError("Disabled webhook must not commit a transaction");
            }

            @Override
            public void rollback(TransactionStatus status) {
                throw new AssertionError("Disabled webhook must not roll back a transaction");
            }
        };
        StripeWebhookController controller = new StripeWebhookController(new DriverManagerDataSource(),
                new ObjectMapper(), "", false, null, transactionManager);

        var response = controller.handleStripeWebhook("unused", "unused");

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, response.getStatusCode());
        assertEquals("Billing is temporarily unavailable in this demo", response.getBody());
    }
}
