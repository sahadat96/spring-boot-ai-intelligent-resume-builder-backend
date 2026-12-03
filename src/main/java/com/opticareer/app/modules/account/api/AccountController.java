package com.opticareer.app.modules.account.api;

import com.opticareer.app.modules.account.AccountApi;
import com.opticareer.app.modules.account.AccountApi.Profile;
import com.opticareer.app.modules.account.application.AccountOverviewService;
import com.opticareer.app.modules.account.application.AccountOverviewService.AccountOverviewView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@Tag(
    name = "Account",
    description = "Account Overview (Profile, My Resumes, At a Glance, Career Targets, Skill Snapshot, Recent Activity) and Edit Profile endpoints.")
@RestController
@RequestMapping("/api/v1/account")
public class AccountController {

    private final AccountOverviewService overviewService;
    private final AccountApi accountApi;

    public AccountController(AccountOverviewService overviewService, AccountApi accountApi) {
        this.overviewService = overviewService;
        this.accountApi = accountApi;
    }

    public record UpdateProfileRequest(
        @Size(max = 150) String fullName,
        @Size(max = 100) String firstName,
        @Size(max = 100) String lastName,
        @Size(max = 150) String headline,
        @Size(max = 2000) String about,
        @Size(max = 100) String country,
        @Size(max = 100) String visaStatus
    ) {}

    @Operation(summary = "Get full Account Overview data for the signed-in user")
    @GetMapping
    public AccountOverviewView getAccountOverview(JwtAuthenticationToken auth) {
        return overviewService.getAccountOverview(ownerId(auth));
    }

    @Operation(summary = "Get current user profile")
    @GetMapping("/profile")
    public Profile getProfile(JwtAuthenticationToken auth) {
        return accountApi.profile(ownerId(auth));
    }

    @Operation(summary = "Update user profile ('Edit Profile' button)")
    @PutMapping("/profile")
    public Profile updateProfile(
            @Valid @RequestBody UpdateProfileRequest req,
            JwtAuthenticationToken auth) {
        return accountApi.updateProfile(
            ownerId(auth),
            req.fullName(),
            req.firstName(),
            req.lastName(),
            req.headline(),
            req.about(),
            req.country(),
            req.visaStatus()
        );
    }

    private static UUID ownerId(JwtAuthenticationToken auth) {
        return UUID.fromString(auth.getName());
    }
}
