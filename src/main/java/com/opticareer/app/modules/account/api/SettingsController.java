package com.opticareer.app.modules.account.api;

import com.opticareer.app.modules.account.application.SettingsService;
import com.opticareer.app.modules.account.application.SettingsService.*;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@Tag(
    name = "Settings",
    description = "Manage Profile, Account (Country & Visa Status), Notification Preferences, Billing, Password, and Account Deletion.")
@RestController
@RequestMapping("/api/v1/settings")
public class SettingsController {

    private final SettingsService service;

    public SettingsController(SettingsService service) {
        this.service = service;
    }

    public record UpdateProfileSettingsRequest(
        @Size(max = 100) String firstName,
        @Size(max = 100) String lastName,
        @Size(max = 150) String headline,
        @Size(max = 2000) String about
    ) {}

    public record UpdateAccountSettingsRequest(
        @Size(max = 100) String country,
        @Size(max = 100) String visaStatus
    ) {}

    public record UpdateNotificationsRequest(
        boolean weeklyResumeTips,
        boolean jobMatchAlerts,
        boolean productUpdates,
        boolean accountAndBilling
    ) {}

    public record UpdatePasswordRequest(
        @NotBlank String currentPassword,
        @NotBlank @Size(min = 12, max = 72, message = "Password must be between 12 and 72 characters") String newPassword
    ) {}

    @Operation(summary = "Get all settings tabs (Profile, Account, Notifications, Billing, Security)")
    @GetMapping
    public SettingsOverview getSettings(JwtAuthenticationToken auth) {
        return service.getSettings(ownerId(auth));
    }

    @Operation(summary = "Update Profile tab (First Name, Last Name, Headline, About)")
    @PutMapping("/profile")
    public ProfileSettings updateProfile(
            @Valid @RequestBody UpdateProfileSettingsRequest req,
            JwtAuthenticationToken auth) {
        return service.updateProfile(ownerId(auth), req.firstName(), req.lastName(), req.headline(), req.about());
    }

    @Operation(summary = "Update Account tab (Country, Visa Status)")
    @PutMapping("/account")
    public AccountSettings updateAccount(
            @Valid @RequestBody UpdateAccountSettingsRequest req,
            JwtAuthenticationToken auth) {
        return service.updateAccount(ownerId(auth), req.country(), req.visaStatus());
    }

    @Operation(summary = "Get Notification Preferences")
    @GetMapping("/notifications")
    public NotificationSettings getNotifications(JwtAuthenticationToken auth) {
        return service.getNotifications(ownerId(auth));
    }

    @Operation(summary = "Update Notification Preferences")
    @PutMapping("/notifications")
    public NotificationSettings updateNotifications(
            @Valid @RequestBody UpdateNotificationsRequest req,
            JwtAuthenticationToken auth) {
        return service.updateNotifications(
            ownerId(auth),
            req.weeklyResumeTips(),
            req.jobMatchAlerts(),
            req.productUpdates(),
            req.accountAndBilling()
        );
    }

    @Operation(summary = "Get Billing summary for Settings")
    @GetMapping("/billing")
    public BillingSettings getBilling(JwtAuthenticationToken auth) {
        return service.getBilling(ownerId(auth));
    }

    @Operation(summary = "Update account password")
    @PostMapping("/security/password")
    public ResponseEntity<Map<String, String>> updatePassword(
            @Valid @RequestBody UpdatePasswordRequest req,
            JwtAuthenticationToken auth) {
        service.updatePassword(ownerId(auth), req.currentPassword(), req.newPassword());
        return ResponseEntity.ok(Map.of("message", "Password updated successfully."));
    }

    @Operation(summary = "Permanently request account deletion")
    @DeleteMapping("/security/account")
    public ResponseEntity<Void> deleteAccount(JwtAuthenticationToken auth) {
        service.requestAccountDeletion(ownerId(auth));
        return ResponseEntity.noContent().build();
    }

    private static UUID ownerId(JwtAuthenticationToken auth) {
        return UUID.fromString(auth.getName());
    }
}
