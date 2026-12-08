package com.saas.platform.billing;

import com.saas.platform.auth.JwtTokenProvider.JwtAuthentication;
import com.saas.platform.tenant.Tenant;
import com.saas.platform.tenant.TenantContext;
import com.saas.platform.tenant.TenantRepository;
import com.stripe.Stripe;
import com.stripe.model.Customer;
import com.stripe.model.PaymentMethod;
import com.stripe.model.checkout.Session;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.PaymentMethodDetachParams;
import com.stripe.param.checkout.SessionCreateParams;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/billing")
public class BillingController {
    private static final Logger log = LoggerFactory.getLogger(BillingController.class);

    private final boolean billingEnabled;
    private final String stripeSecretKey;
    private final TenantRepository tenantRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final InvoiceRepository invoiceRepository;
    private final PaymentMethodRepository paymentMethodRepository;
    private final BillingAuthorizationService authorizationService;
    private final SubscriptionLifecycleService lifecycleService;
    private final UsageCalculationService usageCalculationService;
    private final BillingNotificationService billingNotificationService;

    public BillingController(@Value("${APP_BILLING_ENABLED:true}") boolean billingEnabled,
                              @Value("${STRIPE_SECRET_KEY:}") String stripeSecretKey,
                              TenantRepository tenantRepository,
                              SubscriptionRepository subscriptionRepository,
                              InvoiceRepository invoiceRepository,
                              PaymentMethodRepository paymentMethodRepository,
                              BillingAuthorizationService authorizationService,
                              SubscriptionLifecycleService lifecycleService,
                              UsageCalculationService usageCalculationService,
                              BillingNotificationService billingNotificationService) {
        this.billingEnabled = billingEnabled;
        this.stripeSecretKey = stripeSecretKey;
        this.tenantRepository = tenantRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.invoiceRepository = invoiceRepository;
        this.paymentMethodRepository = paymentMethodRepository;
        this.authorizationService = authorizationService;
        this.lifecycleService = lifecycleService;
        this.usageCalculationService = usageCalculationService;
        this.billingNotificationService = billingNotificationService;
    }

    // ---- Checkout / Portal (Part 5: OWNER only) --------------------------------------------

    @PostMapping("/checkout-session")
    public ResponseEntity<CheckoutSessionResponse> createCheckoutSession(@Valid @RequestBody CheckoutSessionRequest request,
                                                                          @AuthenticationPrincipal JwtAuthentication principal) throws Exception {
        authorizationService.requireOwner(principal);
        ensureBillingEnabled();
        Stripe.apiKey = requireStripeSecretKey();
        SessionCreateParams params = SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
            .setSuccessUrl(request.successUrl())
            .setCancelUrl(request.cancelUrl())
            .addLineItem(SessionCreateParams.LineItem.builder()
                .setPrice(request.priceId())
                .setQuantity(1L)
                .build())
            .putMetadata("tenantId", TenantContext.getCurrentTenant())
            .build();
        Session session = Session.create(params);
        return ResponseEntity.ok(new CheckoutSessionResponse(session.getId(), session.getUrl()));
    }

    @PostMapping("/portal-session")
    public ResponseEntity<PortalSessionResponse> createPortalSession(@Valid @RequestBody PortalSessionRequest request,
                                                                      @AuthenticationPrincipal JwtAuthentication principal) throws Exception {
        authorizationService.requireOwner(principal);
        ensureBillingEnabled();
        Stripe.apiKey = requireStripeSecretKey();
        String tenantId = TenantContext.getCurrentTenant();
        Tenant tenant = tenantRepository.findById(tenantId)
            .orElseThrow(() -> new IllegalStateException("Tenant not found: " + tenantId));

        String customerId = tenant.getStripeCustomerId();
        if (customerId == null || customerId.isBlank()) {
            CustomerCreateParams customerParams = CustomerCreateParams.builder()
                .setName(tenant.getName())
                .setEmail(tenant.getBillingEmail())
                .putMetadata("tenantId", tenantId)
                .build();
            Customer customer = Customer.create(customerParams);
            customerId = customer.getId();
            tenant.setStripeCustomerId(customerId);
            tenantRepository.save(tenant);
        }

        com.stripe.param.billingportal.SessionCreateParams portalParams = com.stripe.param.billingportal.SessionCreateParams.builder()
            .setCustomer(customerId)
            .setReturnUrl(request.returnUrl())
            .build();
        com.stripe.model.billingportal.Session portalSession = com.stripe.model.billingportal.Session.create(portalParams);
        return ResponseEntity.ok(new PortalSessionResponse(portalSession.getUrl()));
    }

    // ---- Subscription lifecycle (Part 1, 7, 10) --------------------------------------------

    @GetMapping("/subscription")
    public ResponseEntity<SubscriptionResponse> getSubscription(@AuthenticationPrincipal JwtAuthentication principal) {
        authorizationService.requireOwner(principal);
        ensureBillingEnabled();
        Subscription sub = subscriptionRepository.findByTenantId(principal.tenantId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No subscription for this workspace"));
        return ResponseEntity.ok(SubscriptionResponse.from(sub));
    }

    /** Part 7: cancel immediately, or at period end (default: at period end). */
    @PostMapping("/subscription/cancel")
    @Transactional
    public ResponseEntity<SubscriptionResponse> cancelSubscription(@RequestBody(required = false) CancelRequest request,
                                                                     @AuthenticationPrincipal JwtAuthentication principal) throws Exception {
        authorizationService.requireOwner(principal);
        ensureBillingEnabled();
        boolean immediate = request != null && request.immediate();
        Subscription sub = subscriptionRepository.findWithLockByTenantId(principal.tenantId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No subscription for this workspace"));

        Stripe.apiKey = requireStripeSecretKey();
        if (sub.getStripeSubscriptionId() != null) {
            com.stripe.model.Subscription stripeSub = com.stripe.model.Subscription.retrieve(sub.getStripeSubscriptionId());
            if (immediate) {
                stripeSub.cancel();
            } else {
                stripeSub.update(Map.of("cancel_at_period_end", true));
            }
        }

        if (immediate) {
            lifecycleService.transition(sub, SubscriptionStatus.CANCELED, "manual-cancel-immediate");
            lifecycleService.transition(sub, SubscriptionStatus.EXPIRED, "manual-cancel-immediate-finalize");
            sub.setPlan("FREE");
        } else {
            sub.setCancelAtPeriodEnd(true);
        }
        subscriptionRepository.save(sub);
        billingNotificationService.subscriptionCancelled(sub.getTenant(), immediate);
        return ResponseEntity.ok(SubscriptionResponse.from(sub));
    }

    /** Part 7: resume before the scheduled cancellation takes effect. */
    @PostMapping("/subscription/resume")
    @Transactional
    public ResponseEntity<SubscriptionResponse> resumeSubscription(@AuthenticationPrincipal JwtAuthentication principal) throws Exception {
        authorizationService.requireOwner(principal);
        ensureBillingEnabled();
        Subscription sub = subscriptionRepository.findWithLockByTenantId(principal.tenantId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No subscription for this workspace"));
        if (sub.getStatus() == SubscriptionStatus.EXPIRED || sub.getStatus() == SubscriptionStatus.CANCELED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Subscription already ended; start a new checkout instead");
        }
        Stripe.apiKey = requireStripeSecretKey();
        if (sub.getStripeSubscriptionId() != null) {
            com.stripe.model.Subscription stripeSub = com.stripe.model.Subscription.retrieve(sub.getStripeSubscriptionId());
            stripeSub.update(Map.of("cancel_at_period_end", false));
        }
        sub.setCancelAtPeriodEnd(false);
        subscriptionRepository.save(sub);
        return ResponseEntity.ok(SubscriptionResponse.from(sub));
    }

    /** Part 10: upgrade is immediate + prorated; downgrade is scheduled for period end. */
    @PostMapping("/subscription/plan")
    @Transactional
    public ResponseEntity<SubscriptionResponse> changePlan(@Valid @RequestBody ChangePlanRequest request,
                                                             @AuthenticationPrincipal JwtAuthentication principal) throws Exception {
        authorizationService.requireOwner(principal);
        ensureBillingEnabled();
        Subscription sub = subscriptionRepository.findWithLockByTenantId(principal.tenantId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No subscription for this workspace"));
        if (sub.getStripeSubscriptionId() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "No active Stripe subscription to modify; use checkout for a first purchase");
        }
        Stripe.apiKey = requireStripeSecretKey();
        com.stripe.model.Subscription stripeSub = com.stripe.model.Subscription.retrieve(sub.getStripeSubscriptionId());
        String currentItemId = stripeSub.getItems().getData().get(0).getId();

        if (request.immediate()) {
            // Upgrade: swap price now with prorated invoice items.
            stripeSub.update(Map.of(
                    "items", List.of(Map.of("id", currentItemId, "price", request.priceId())),
                    "proration_behavior", "create_prorations"
            ));
            sub.setPlan(request.priceId());
            sub.setPendingPlan(null);
            sub.setPendingPlanEffectiveAt(null);
        } else {
            // Downgrade: schedule for end of current period, no proration applied now.
            sub.setPendingPlan(request.priceId());
            sub.setPendingPlanEffectiveAt(sub.getCurrentPeriodEnd() != null ? sub.getCurrentPeriodEnd() : Instant.now());
        }
        subscriptionRepository.save(sub);
        return ResponseEntity.ok(SubscriptionResponse.from(sub));
    }

    // ---- Usage (Part 4) ----------------------------------------------------------------------

    @GetMapping("/usage")
    public ResponseEntity<Map<String, Long>> getUsage(@AuthenticationPrincipal JwtAuthentication principal) {
        authorizationService.requireOwner(principal);
        ensureBillingEnabled();
        return ResponseEntity.ok(usageCalculationService.recalculate(principal.tenantId()));
    }

    // ---- Invoices / Billing History (Part 3, 8) ----------------------------------------------

    @GetMapping("/invoices")
    public ResponseEntity<Page<InvoiceResponse>> listInvoices(@AuthenticationPrincipal JwtAuthentication principal,
                                                                @RequestParam(defaultValue = "0") int page,
                                                                @RequestParam(defaultValue = "20") int size,
                                                                @RequestParam(required = false) String status,
                                                                @RequestParam(defaultValue = "createdAt") String sortBy,
                                                                @RequestParam(defaultValue = "desc") String sortDir) {
        authorizationService.requireOwner(principal);
        ensureBillingEnabled();
        String safeSort = switch (sortBy) {
            case "invoiceNumber", "amountDue", "tax", "currency", "status", "dueDate", "paidAt", "createdAt" -> sortBy;
            default -> "createdAt";
        };
        Sort.Direction direction = "asc".equalsIgnoreCase(sortDir) ? Sort.Direction.ASC : Sort.Direction.DESC;
        PageRequest pageRequest = PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100), Sort.by(direction, safeSort));
        Page<Invoice> invoices = (status == null || status.isBlank())
                ? invoiceRepository.findByTenantIdOrderByCreatedAtDesc(principal.tenantId(), pageRequest)
                : invoiceRepository.findByTenantIdAndStatusOrderByCreatedAtDesc(principal.tenantId(), status.toUpperCase(), pageRequest);
        return ResponseEntity.ok(invoices.map(InvoiceResponse::from));
    }

    @GetMapping("/invoices/{id}")
    public ResponseEntity<InvoiceResponse> getInvoice(@PathVariable("id") java.util.UUID id,
                                                        @AuthenticationPrincipal JwtAuthentication principal) {
        authorizationService.requireOwner(principal);
        ensureBillingEnabled();
        Invoice invoice = invoiceRepository.findById(id)
                .filter(i -> i.getTenant().getId().equals(principal.tenantId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Invoice not found"));
        return ResponseEntity.ok(InvoiceResponse.from(invoice));
    }

    // ---- Payment methods (Part 9) --------------------------------------------------------------

    @GetMapping("/payment-methods")
    public ResponseEntity<List<PaymentMethodResponse>> listPaymentMethods(@AuthenticationPrincipal JwtAuthentication principal) {
        authorizationService.requireOwner(principal);
        ensureBillingEnabled();
        return ResponseEntity.ok(paymentMethodRepository
                .findByTenantIdAndRemovedAtIsNullOrderByIsDefaultDescCreatedAtDesc(principal.tenantId())
                .stream().map(PaymentMethodResponse::from).toList());
    }

    @DeleteMapping("/payment-methods/{id}")
    @Transactional
    public ResponseEntity<Void> removePaymentMethod(@PathVariable("id") java.util.UUID id,
                                                       @AuthenticationPrincipal JwtAuthentication principal) throws Exception {
        authorizationService.requireOwner(principal);
        ensureBillingEnabled();
        PaymentMethodRecord record = paymentMethodRepository.findById(id)
                .filter(pm -> pm.getTenant().getId().equals(principal.tenantId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment method not found"));
        Stripe.apiKey = requireStripeSecretKey();
        PaymentMethod.retrieve(record.getStripePaymentMethodId()).detach(PaymentMethodDetachParams.builder().build());
        record.setRemovedAt(Instant.now());
        paymentMethodRepository.save(record);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/payment-methods/{id}/default")
    @Transactional
    public ResponseEntity<Void> setDefaultPaymentMethod(@PathVariable("id") java.util.UUID id,
                                                          @AuthenticationPrincipal JwtAuthentication principal) throws Exception {
        authorizationService.requireOwner(principal);
        ensureBillingEnabled();
        PaymentMethodRecord record = paymentMethodRepository.findById(id)
                .filter(pm -> pm.getTenant().getId().equals(principal.tenantId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Payment method not found"));
        Tenant tenant = record.getTenant();
        Stripe.apiKey = requireStripeSecretKey();
        if (tenant.getStripeCustomerId() != null) {
            Customer customer = Customer.retrieve(tenant.getStripeCustomerId());
            customer.update(Map.of("invoice_settings", Map.of("default_payment_method", record.getStripePaymentMethodId())));
        }
        List<PaymentMethodRecord> all = paymentMethodRepository.findByTenantIdAndRemovedAtIsNullOrderByIsDefaultDescCreatedAtDesc(principal.tenantId());
        for (PaymentMethodRecord pm : all) {
            pm.setDefault(pm.getId().equals(id));
            paymentMethodRepository.save(pm);
        }
        subscriptionRepository.findByTenantId(principal.tenantId()).ifPresent(sub -> {
            sub.setDefaultPaymentMethodId(record.getStripePaymentMethodId());
            subscriptionRepository.save(sub);
        });
        return ResponseEntity.noContent().build();
    }

    private String requireStripeSecretKey() {
        if (stripeSecretKey == null || stripeSecretKey.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Stripe is not configured");
        }
        return stripeSecretKey;
    }

    private void ensureBillingEnabled() {
        if (!billingEnabled) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Billing is temporarily unavailable in this demo");
        }
    }

    // ---- DTOs ----------------------------------------------------------------------------------

    public record CheckoutSessionRequest(@NotBlank String priceId, @NotBlank String successUrl, @NotBlank String cancelUrl) {}
    public record CheckoutSessionResponse(String id, String url) {}
    public record PortalSessionRequest(@NotBlank String returnUrl) {}
    public record PortalSessionResponse(String url) {}
    public record CancelRequest(boolean immediate) {}
    public record ChangePlanRequest(@NotBlank String priceId, boolean immediate) {}

    public record SubscriptionResponse(String plan, String status, String billingInterval, Instant currentPeriodStart,
                                        Instant currentPeriodEnd, Instant trialEnd, boolean cancelAtPeriodEnd,
                                        Instant gracePeriodEnd, String pendingPlan, Instant pendingPlanEffectiveAt) {
        static SubscriptionResponse from(Subscription s) {
            return new SubscriptionResponse(s.getPlan(), s.getStatus().name(), s.getBillingInterval(),
                    s.getCurrentPeriodStart(), s.getCurrentPeriodEnd(), s.getTrialEnd(), s.isCancelAtPeriodEnd(),
                    s.getGracePeriodEnd(), s.getPendingPlan(), s.getPendingPlanEffectiveAt());
        }
    }

    public record InvoiceResponse(java.util.UUID id, String invoiceNumber, String plan, long amountDue, long amountPaid, long tax,
                                   String currency, String status, String hostedInvoiceUrl, String invoicePdfUrl,
                                   String paymentMethod, Instant dueDate, Instant paidAt, Instant createdAt) {
        static InvoiceResponse from(Invoice i) {
            return new InvoiceResponse(i.getId(), i.getInvoiceNumber(),
                    i.getSubscription() != null ? i.getSubscription().getPlan() : null,
                    i.getAmountDue(), i.getAmountPaid(), i.getTax(),
                    i.getCurrency(), i.getStatus(), i.getHostedInvoiceUrl(), i.getInvoicePdfUrl(),
                    i.getPaymentMethodSummary(), i.getDueDate(), i.getPaidAt(), i.getCreatedAt());
        }
    }

    public record PaymentMethodResponse(java.util.UUID id, String brand, String last4, Integer expMonth, Integer expYear,
                                         String cardHolder, boolean isDefault, boolean expired) {
        static PaymentMethodResponse from(PaymentMethodRecord pm) {
            return new PaymentMethodResponse(pm.getId(), pm.getBrand(), pm.getLast4(), pm.getExpMonth(), pm.getExpYear(),
                    pm.getCardHolder(), pm.isDefault(), pm.isExpired());
        }
    }
}
