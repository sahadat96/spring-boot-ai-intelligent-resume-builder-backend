package com.opticareer.app.modules.billing.api;

import com.opticareer.app.modules.billing.application.StripeBillingService;
import com.opticareer.app.modules.billing.application.StripeBillingService.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Billing & Stripe", description = "Pricing plans, Stripe Checkout, Webhook processing, Subscription status, and Email Receipts.")
@RestController
public class BillingController {

    private final StripeBillingService billingService;

    public BillingController(StripeBillingService billingService) {
        this.billingService = billingService;
    }

    public record CheckoutRequest(
        @NotBlank String planCode,
        String interval,
        String email,
        String successUrl,
        String cancelUrl
    ) {}

    @Operation(summary = "List public pricing plans (FREE, PRO, PRO_PLUS)")
    @GetMapping("/api/v1/billing/plans")
    public List<PlanView> listPlans() {
        return billingService.listPlans();
    }

    @Operation(summary = "Create Stripe Checkout session (or activate in sandbox mode) and send receipt email")
    @PostMapping("/api/v1/billing/checkout")
    public CheckoutResult createCheckout(
            @Valid @RequestBody CheckoutRequest req,
            JwtAuthenticationToken auth) {
        return billingService.createCheckout(
            UUID.fromString(auth.getName()),
            new CheckoutCommand(req.planCode(), req.interval(), req.email(), req.successUrl(), req.cancelUrl())
        );
    }

    @Operation(summary = "Get current user's subscription status")
    @GetMapping("/api/v1/billing/subscription")
    public SubscriptionView getSubscription(JwtAuthenticationToken auth) {
        return billingService.getSubscription(UUID.fromString(auth.getName()));
    }

    @Operation(summary = "Cancel active subscription at period end and send confirmation email")
    @PostMapping("/api/v1/billing/subscription/cancel")
    public SubscriptionView cancelSubscription(JwtAuthenticationToken auth) {
        return billingService.cancelSubscription(UUID.fromString(auth.getName()));
    }

    @Operation(summary = "Stripe webhook receiver (checkout.session.completed, customer.subscription.deleted)")
    @PostMapping("/api/v1/webhooks/stripe")
    public ResponseEntity<Void> stripeWebhook(
            @RequestBody String payload,
            @RequestHeader(value = "Stripe-Signature", required = false) String sigHeader) {
        billingService.handleStripeWebhook(payload, sigHeader);
        return ResponseEntity.ok().build();
    }
}
