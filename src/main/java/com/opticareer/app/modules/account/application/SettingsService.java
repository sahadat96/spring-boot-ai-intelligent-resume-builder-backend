package com.opticareer.app.modules.account.application;

import com.opticareer.app.modules.account.AccountApi;
import com.opticareer.app.modules.account.AccountApi.Profile;
import com.opticareer.app.modules.account.infrastructure.persistence.NotificationPreferencesEntity;
import com.opticareer.app.modules.account.infrastructure.persistence.NotificationPreferencesJpaRepository;
import com.opticareer.app.modules.dashboard.application.PlanInfoPort;
import com.opticareer.app.modules.identity.IdentityApi;
import com.opticareer.app.shared.id.UuidV7;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SettingsService {

    private final AccountApi accountApi;
    private final IdentityApi identityApi;
    private final PlanInfoPort planInfoPort;
    private final NotificationPreferencesJpaRepository notifRepo;
    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder(12);
    private final @Nullable JdbcTemplate jdbc;

    public SettingsService(
            AccountApi accountApi,
            IdentityApi identityApi,
            PlanInfoPort planInfoPort,
            NotificationPreferencesJpaRepository notifRepo,
            @Nullable JdbcTemplate jdbc) {
        this.accountApi = accountApi;
        this.identityApi = identityApi;
        this.planInfoPort = planInfoPort;
        this.notifRepo = notifRepo;
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public SettingsOverview getSettings(UUID ownerId) {
        Profile profile = accountApi.profile(ownerId);
        String email = "";
        try {
            email = identityApi.user(ownerId).email();
        } catch (Exception ignored) {
        }
        NotificationSettings notifications = getNotifications(ownerId);
        BillingSettings billing = getBilling(ownerId);
        return new SettingsOverview(
            new ProfileSettings(profile.firstName(), profile.lastName(), profile.headline(), profile.about()),
            new AccountSettings(email, profile.country(), profile.visaStatus()),
            notifications,
            billing,
            new SecuritySettings(false)
        );
    }

    @Transactional
    public ProfileSettings updateProfile(UUID ownerId, String firstName, String lastName, String headline, String about) {
        String fullName = ((firstName != null ? firstName.strip() : "") + " " + (lastName != null ? lastName.strip() : "")).strip();
        Profile updated = accountApi.updateProfile(
            ownerId,
            fullName.isBlank() ? null : fullName,
            firstName,
            lastName,
            headline,
            about,
            null,
            null
        );
        return new ProfileSettings(updated.firstName(), updated.lastName(), updated.headline(), updated.about());
    }

    @Transactional
    public AccountSettings updateAccount(UUID ownerId, String country, String visaStatus) {
        Profile updated = accountApi.updateProfile(ownerId, null, null, null, null, null, country, visaStatus);
        String email = "";
        try {
            email = identityApi.user(ownerId).email();
        } catch (Exception ignored) {
        }
        return new AccountSettings(email, updated.country(), updated.visaStatus());
    }

    @Transactional(readOnly = true)
    public NotificationSettings getNotifications(UUID ownerId) {
        return notifRepo.findById(ownerId)
            .map(e -> new NotificationSettings(e.weeklyTips, e.jobAlerts, e.productUpdates, e.accountBilling))
            .orElse(new NotificationSettings(true, true, false, true));
    }

    @Transactional
    public NotificationSettings updateNotifications(
            UUID ownerId, boolean weeklyTips, boolean jobAlerts, boolean productUpdates, boolean accountBilling) {
        NotificationPreferencesEntity e = notifRepo.findById(ownerId).orElseGet(NotificationPreferencesEntity::new);
        e.userId = ownerId;
        e.weeklyTips = weeklyTips;
        e.jobAlerts = jobAlerts;
        e.productUpdates = productUpdates;
        e.accountBilling = accountBilling;
        NotificationPreferencesEntity saved = notifRepo.save(e);
        return new NotificationSettings(saved.weeklyTips, saved.jobAlerts, saved.productUpdates, saved.accountBilling);
    }

    @Transactional(readOnly = true)
    public BillingSettings getBilling(UUID ownerId) {
        PlanInfoPort.PlanInfo plan = planInfoPort.currentPlan(ownerId);
        boolean isPaid = plan.code() != null && !"FREE".equalsIgnoreCase(plan.code());
        String priceLabel = isPaid ? "$12 / month" : "$0 / month";
        return new BillingSettings(
            plan.code(),
            plan.label(),
            priceLabel,
            isPaid ? "Visa ending 4242" : "No payment method",
            isPaid
        );
    }

    @Transactional
    public void updatePassword(UUID ownerId, String currentPassword, String newPassword) {
        Profile profile = accountApi.profile(ownerId);
        String email = "";
        try {
            email = identityApi.user(ownerId).email();
        } catch (Exception ignored) {
        }
        com.opticareer.app.modules.identity.domain.PasswordPolicy.validate(
            newPassword, email, profile != null ? profile.fullName() : null);
        identityApi.reauthenticate(ownerId, currentPassword, null);
        if (jdbc != null) {
            jdbc.update(
                "UPDATE identity.credentials SET password_hash = ?, updated_at = now() WHERE user_id = ?",
                passwordEncoder.encode(newPassword),
                ownerId
            );
        }
    }

    @Transactional
    public void requestAccountDeletion(UUID ownerId) {
        if (jdbc != null) {
            jdbc.update(
                """
                INSERT INTO account.deletion_requests (id, user_id, audit_id, execute_after)
                VALUES (?, ?, ?, ?)
                ON CONFLICT (user_id) DO NOTHING
                """,
                UuidV7.next(),
                ownerId,
                UuidV7.next(),
                Instant.now().plus(30, ChronoUnit.DAYS)
            );
        }
        identityApi.block(ownerId);
    }

    public record ProfileSettings(String firstName, String lastName, String headline, String about) {}
    public record AccountSettings(String email, String country, String visaStatus) {}
    public record NotificationSettings(boolean weeklyResumeTips, boolean jobMatchAlerts, boolean productUpdates, boolean accountAndBilling) {}
    public record BillingSettings(String planCode, String planName, String priceLabel, String paymentMethodLabel, boolean canCancel) {}
    public record SecuritySettings(boolean twoFactorEnabled) {}

    public record SettingsOverview(
        ProfileSettings profile,
        AccountSettings account,
        NotificationSettings notifications,
        BillingSettings billing,
        SecuritySettings security
    ) {}
}
