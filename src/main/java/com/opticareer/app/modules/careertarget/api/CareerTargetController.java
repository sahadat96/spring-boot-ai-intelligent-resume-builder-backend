package com.opticareer.app.modules.careertarget.api;

import com.opticareer.app.modules.account.AccountApi.Profile;
import com.opticareer.app.modules.careertarget.application.CareerTargetService;
import com.opticareer.app.modules.careertarget.application.CareerTargetService.CareerTargetsView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.util.UUID;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@Tag(name = "Career Targets", description = "Role fit ranking, market intelligence, salary/demand/competition, H1B/OPT signals, and Top States to Apply.")
@RestController
@RequestMapping("/api/v1/career-targets")
public class CareerTargetController {

    private final CareerTargetService service;

    public CareerTargetController(CareerTargetService service) {
        this.service = service;
    }

    public record SelectRoleRequest(@NotBlank String roleTitle) {}

    @Operation(summary = "Get ranked Career Targets with market intelligence and Top States to Apply")
    @GetMapping
    public CareerTargetsView getCareerTargets(
            @RequestParam(required = false) String role,
            @RequestParam(defaultValue = "6") @Min(1) @Max(15) int limit,
            JwtAuthenticationToken auth) {
        return service.getCareerTargets(UUID.fromString(auth.getName()), role, limit);
    }

    @Operation(summary = "Save a primary Career Target role to the user's profile")
    @PostMapping("/select")
    public Profile selectPrimaryRole(
            @Valid @RequestBody SelectRoleRequest req,
            JwtAuthenticationToken auth) {
        return service.selectPrimaryTargetRole(UUID.fromString(auth.getName()), req.roleTitle());
    }
}
