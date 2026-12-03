package com.opticareer.app.modules.billing.application;

import com.opticareer.app.modules.dashboard.application.PlanInfoPort;
import com.opticareer.app.modules.identity.IdentityApi;
import com.opticareer.app.platform.config.AppProperties;
import com.opticareer.app.platform.json.Json;
import com.opticareer.app.platform.mail.EmailService;
import com.opticareer.app.shared.error.DomainException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

@Service
public class StripeBillingService {

    private static final Logger log = LoggerFactory.getLogger(StripeBillingService.class);

    private final AppProperties.Stripe stripeConfig;
    private final PlanInfoPort planInfoPort;
    private final IdentityApi identityApi;
    private final EmailService emailService;
    private final Json json;
    private final @Nullable JdbcTemplate jdbc;
    private final HttpClient httpClient;

    public StripeBillingService(
            AppProperties properties,
            PlanInfoPort planInfoPort,
            IdentityApi identityApi,
            EmailService emailService,
            Json json,
            @Nullable JdbcTemplate jdbc) {
        this.stripeConfig = properties.stripe();
        this.planInfoPort = planInfoPort;
        this.identityApi = identityApi;
        this.emailService = emailService;
        this.json = json;
        this.jdbc = jdbc;
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    }

    public List<PlanView> listPlans() {
        return List.of(
            new PlanView("FREE", "Free", 0, 0, "USD", List.of(
                "1 Resume Analysis (monthly reset)",
                "Basic ATS score",
                "Limited Skill Gap (top 3)",
                "1 Career Target suggestion"
            )),
            new PlanView("PRO", "Student Pro", 1200, 5800, "USD", List.of(
                "Unlimited resume analysis",
                "Full detailed report: Overview, Skill Gap, Career Targets",
                "Resume version history",
                "Cover Letter Builder (Quick + From Scratch)",
                "Download as PDF / DOCX"
            )),
            new PlanView("PRO_PLUS", "Student Pro Plus", 1500, 7200, "USD", List.of(
                "Everything in Student Pro",
                "AI tailored resume per job",
                "AI tailored cover letter per job",
                "Priority processing"
            ))
        );
    }

    @Transactional
    public CheckoutResult createCheckout(UUID ownerId, CheckoutCommand cmd) {
        String planCode = normalizePlanCode(cmd.planCode());
        if ("FREE".equals(planCode)) {
            throw DomainException.invalid("Cannot create checkout for FREE plan.");
        }
        String interval = "SIX_MONTHS".equalsIgnoreCase(cmd.interval()) ? "SIX_MONTHS" : "MONTHLY";
        int amountCents = resolveAmountCents(planCode, interval);
        String planName = "PRO_PLUS".equals(planCode) ? "Student Pro Plus" : "Student Pro";
        String email = resolveEmail(ownerId, cmd.email());

        String successUrl = !isBlank(cmd.successUrl()) ? cmd.successUrl() : "http://localhost:3000/dashboard?payment=success";
        String cancelUrl = !isBlank(cmd.cancelUrl()) ? cmd.cancelUrl() : "http://localhost:3000/pricing?payment=cancelled";

        if (stripeConfig.enabled() && !isBlank(stripeConfig.apiKey())) {
            try {
                return createStripeCheckoutSession(ownerId, planCode, planName, interval, amountCents, email, successUrl, cancelUrl);
            } catch (Exception e) {
                log.error("Stripe Checkout session creation failed: {}", e.getMessage());
                throw DomainException.invalid("Unable to initialize Stripe checkout: " + e.getMessage());
            }
        }

        // Sandbox / local dev fallback when STRIPE_SECRET_KEY is not configured
        String simSubId = "sim_sub_" + UUID.randomUUID().toString().substring(0, 12);
        String simCustId = "sim_cus_" + ownerId.toString().substring(0, 8);
        Instant periodEnd = Instant.now().plus("SIX_MONTHS".equals(interval) ? 180 : 30, ChronoUnit.DAYS);
        activateSubscriptionInDb(ownerId, simCustId, simSubId, planCode, periodEnd);
        sendPaymentReceiptEmail(email, planName, interval, amountCents);

        return new CheckoutResult(
            "SIMULATED",
            "sim_cs_" + UUID.randomUUID().toString().substring(0, 12),
            successUrl,
            getSubscription(ownerId)
        );
    }

    @Transactional
    public void handleStripeWebhook(String payload, String sigHeader) {
        if (!isBlank(stripeConfig.webhookSecret())) {
            verifyStripeSignature(payload, sigHeader, stripeConfig.webhookSecret());
        }
        JsonNode event = json.read(payload);
        String eventId = event.path("id").asText("");
        String type = event.path("type").asText("");
        if (eventId.isBlank() || type.isBlank()) {
            throw DomainException.invalid("Invalid Stripe webhook payload.");
        }

        if (jdbc != null) {
            int inserted = jdbc.update(
                "INSERT INTO billing.stripe_events (id, type, processed_at) VALUES (?, ?, now()) ON CONFLICT (id) DO NOTHING",
                eventId, type
            );
            if (inserted == 0) {
                return; // Idempotent duplicate delivery
            }
        }

        JsonNode dataObj = event.path("data").path("object");
        switch (type) {
            case "checkout.session.completed" -> {
                String userIdStr = dataObj.path("metadata").path("userId").asText("");
                String planCode = dataObj.path("metadata").path("planCode").asText("PRO");
                String interval = dataObj.path("metadata").path("interval").asText("MONTHLY");
                String customerId = dataObj.path("customer").asText("cus_" + eventId);
                String subId = dataObj.path("subscription").asText("sub_" + eventId);
                String email = dataObj.path("customer_details").path("email").asText("");

                if (!userIdStr.isBlank()) {
                    UUID ownerId = UUID.fromString(userIdStr);
                    Instant periodEnd = Instant.now().plus("SIX_MONTHS".equals(interval) ? 180 : 30, ChronoUnit.DAYS);
                    activateSubscriptionInDb(ownerId, customerId, subId, normalizePlanCode(planCode), periodEnd);
                    String targetEmail = resolveEmail(ownerId, email);
                    String planName = "PRO_PLUS".equalsIgnoreCase(planCode) ? "Student Pro Plus" : "Student Pro";
                    sendPaymentReceiptEmail(targetEmail, planName, interval, resolveAmountCents(planCode, interval));
                }
            }
            case "customer.subscription.deleted" -> {
                String subId = dataObj.path("id").asText("");
                if (!subId.isBlank() && jdbc != null) {
                    jdbc.update("UPDATE billing.subscriptions SET status = 'CANCELED', updated_at = now() WHERE stripe_sub_id = ?", subId);
                }
            }
            default -> log.debug("Ignored Stripe webhook event type={}", type);
        }
    }

    @Transactional(readOnly = true)
    public SubscriptionView getSubscription(UUID ownerId) {
        PlanInfoPort.PlanInfo plan = planInfoPort.currentPlan(ownerId);
        if (jdbc == null) {
            return new SubscriptionView(plan.code(), plan.label(), "ACTIVE", null, false);
        }
        var rows = jdbc.query(
            "SELECT plan_code, status, current_period_end, cancel_at_period_end FROM billing.subscriptions WHERE user_id = ?",
            (rs, rowNum) -> new SubscriptionView(
                rs.getString("plan_code"),
                plan.label(),
                rs.getString("status"),
                rs.getTimestamp("current_period_end").toInstant(),
                rs.getBoolean("cancel_at_period_end")
            ),
            ownerId
        );
        return rows.isEmpty()
            ? new SubscriptionView("FREE", "Free plan", "ACTIVE", null, false)
            : rows.get(0);
    }

    @Transactional
    public SubscriptionView cancelSubscription(UUID ownerId) {
        if (jdbc != null) {
            jdbc.update(
                "UPDATE billing.subscriptions SET cancel_at_period_end = true, updated_at = now() WHERE user_id = ?",
                ownerId
            );
        }
        String email = resolveEmail(ownerId, null);
        if (!isBlank(email)) {
            emailService.sendNotification(
                email,
                "OptiCareer Subscription Cancellation Confirmed",
                "Your OptiCareer subscription has been scheduled for cancellation at the end of your current billing period. You will retain Pro access until then."
            );
        }
        return getSubscription(ownerId);
    }

    private CheckoutResult createStripeCheckoutSession(
            UUID ownerId, String planCode, String planName, String interval,
            int amountCents, String email, String successUrl, String cancelUrl) throws Exception {
        StringBuilder form = new StringBuilder();
        appendForm(form, "mode", "subscription");
        appendForm(form, "success_url", successUrl);
        appendForm(form, "cancel_url", cancelUrl);
        if (!isBlank(email)) appendForm(form, "customer_email", email);
        appendForm(form, "metadata[userId]", ownerId.toString());
        appendForm(form, "metadata[planCode]", planCode);
        appendForm(form, "metadata[interval]", interval);
        appendForm(form, "line_items[0][quantity]", "1");
        appendForm(form, "line_items[0][price_data][currency]", "usd");
        appendForm(form, "line_items[0][price_data][unit_amount]", String.valueOf(amountCents));
        appendForm(form, "line_items[0][price_data][product_data][name]", "OptiCareer " + planName);
        appendForm(form, "line_items[0][price_data][recurring][interval]", "month");
        appendForm(form, "line_items[0][price_data][recurring][interval_count]", "SIX_MONTHS".equals(interval) ? "6" : "1");

        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("https://api.stripe.com/v1/checkout/sessions"))
            .header("Authorization", "Bearer " + stripeConfig.apiKey().trim())
            .header("Content-Type", "application/x-www-form-urlencoded")
            .timeout(Duration.ofSeconds(15))
            .POST(HttpRequest.BodyPublishers.ofString(form.toString()))
            .build();

        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("Stripe HTTP " + resp.statusCode());
        }
        JsonNode root = json.read(resp.body());
        return new CheckoutResult("STRIPE", root.path("id").asText(), root.path("url").asText(), getSubscription(ownerId));
    }

    private void activateSubscriptionInDb(UUID ownerId, String customerId, String subId, String planCode, Instant periodEnd) {
        if (jdbc == null) return;
        jdbc.update(
            """
            INSERT INTO billing.customers (user_id, stripe_customer_id)
            VALUES (?, ?)
            ON CONFLICT (user_id) DO UPDATE SET stripe_customer_id = EXCLUDED.stripe_customer_id, updated_at = now()
            """,
            ownerId, customerId
        );
        jdbc.update(
            """
            INSERT INTO billing.subscriptions (user_id, plan_code, stripe_sub_id, status, current_period_end, cancel_at_period_end)
            VALUES (?, ?, ?, 'ACTIVE', ?, false)
            ON CONFLICT (user_id) DO UPDATE SET
              plan_code = EXCLUDED.plan_code,
              stripe_sub_id = EXCLUDED.stripe_sub_id,
              status = 'ACTIVE',
              current_period_end = EXCLUDED.current_period_end,
              cancel_at_period_end = false,
              updated_at = now()
            """,
            ownerId, planCode, subId, java.sql.Timestamp.from(periodEnd)
        );
    }

    private void sendPaymentReceiptEmail(String email, String planName, String interval, int amountCents) {
        if (isBlank(email)) return;
        String amountStr = String.format(Locale.US, "$%.2f", amountCents / 100.0);
        String billingCycle = "SIX_MONTHS".equals(interval) ? "6-Month Plan" : "Monthly Plan";
        String message = """
            Thank you for upgrading to OptiCareer %s (%s)!

            Payment Receipt:
            - Plan: %s
            - Billing Cycle: %s
            - Amount Paid: %s USD
            - Status: Active

            All Pro features—including unlimited resume analysis, AI tailoring, Cover Letter Builder, and PDF/DOCX exports—are now unlocked on your account.
            """.formatted(planName, billingCycle, planName, billingCycle, amountStr);
        try {
            emailService.sendNotification(email, "Payment Receipt: Welcome to OptiCareer " + planName, message);
        } catch (Exception e) {
            log.warn("Failed sending payment receipt email to {}: {}", email, e.getMessage());
        }
    }

    private void verifyStripeSignature(String payload, String sigHeader, String secret) {
        if (isBlank(sigHeader)) {
            throw DomainException.invalid("Missing Stripe-Signature header.");
        }
        String timestamp = null;
        String v1 = null;
        for (String part : sigHeader.split(",")) {
            String[] kv = part.trim().split("=", 2);
            if (kv.length == 2) {
                if ("t".equals(kv[0])) timestamp = kv[1];
                if ("v1".equals(kv[0])) v1 = kv[1];
            }
        }
        if (timestamp == null || v1 == null) {
            throw DomainException.invalid("Malformed Stripe-Signature header.");
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] digest = mac.doFinal((timestamp + "." + payload).getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) hex.append(String.format("%02x", b));
            if (!hex.toString().equalsIgnoreCase(v1)) {
                throw DomainException.invalid("Invalid Stripe webhook signature.");
            }
        } catch (DomainException de) {
            throw de;
        } catch (Exception e) {
            throw DomainException.invalid("Unable to verify Stripe webhook signature.");
        }
    }

    private String resolveEmail(UUID ownerId, String fallback) {
        try {
            String e = identityApi.user(ownerId).email();
            if (!isBlank(e)) return e;
        } catch (Exception ignored) {
        }
        return fallback != null ? fallback.strip() : "";
    }

    private static String normalizePlanCode(String raw) {
        if (isBlank(raw)) return "PRO";
        String u = raw.strip().toUpperCase(Locale.ROOT).replace('-', '_');
        return switch (u) {
            case "PRO", "STUDENT_PRO" -> "PRO";
            case "PRO_PLUS", "STUDENT_PRO_PLUS" -> "PRO_PLUS";
            case "FREE" -> "FREE";
            default -> throw DomainException.invalid("Unknown plan code: " + raw);
        };
    }

    private static int resolveAmountCents(String planCode, String interval) {
        boolean sixMonths = "SIX_MONTHS".equalsIgnoreCase(interval);
        return "PRO_PLUS".equals(planCode) ? (sixMonths ? 7200 : 1500) : (sixMonths ? 5800 : 1200);
    }

    private static void appendForm(StringBuilder sb, String key, String val) {
        if (!sb.isEmpty()) sb.append('&');
        sb.append(URLEncoder.encode(key, StandardCharsets.UTF_8))
            .append('=')
            .append(URLEncoder.encode(val, StandardCharsets.UTF_8));
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    public record PlanView(String code, String name, int priceMonthlyCents, int priceSixMonthCents, String currency, List<String> features) {}
    public record CheckoutCommand(String planCode, String interval, String email, String successUrl, String cancelUrl) {}
    public record CheckoutResult(String mode, String sessionId, String checkoutUrl, SubscriptionView subscription) {}
    public record SubscriptionView(String planCode, String planName, String status, Instant currentPeriodEnd, boolean cancelAtPeriodEnd) {}
}
