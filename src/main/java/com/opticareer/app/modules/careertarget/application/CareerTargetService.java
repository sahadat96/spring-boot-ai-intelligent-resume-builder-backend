package com.opticareer.app.modules.careertarget.application;

import com.opticareer.app.modules.account.AccountApi;
import com.opticareer.app.modules.analysis.AnalysisApi;
import com.opticareer.app.modules.analysis.AnalysisApi.CompletedAnalysisSnapshot;
import com.opticareer.app.modules.careertarget.domain.CareerTargetScoringEngine;
import com.opticareer.app.modules.careertarget.domain.CareerTargetScoringEngine.RankedRoleTarget;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CareerTargetService {

    private final AnalysisApi analysisApi;
    private final AccountApi accountApi;
    private final CareerTargetScoringEngine scoringEngine;

    public CareerTargetService(
            AnalysisApi analysisApi,
            AccountApi accountApi,
            CareerTargetScoringEngine scoringEngine) {
        this.analysisApi = analysisApi;
        this.accountApi = accountApi;
        this.scoringEngine = scoringEngine;
    }

    @Transactional(readOnly = true)
    public CareerTargetsView getCareerTargets(UUID ownerId, String requestedRole, int limit) {
        AccountApi.Profile profile = accountApi.profile(ownerId);
        Optional<CompletedAnalysisSnapshot> latest = analysisApi.latestCompletedAnalysis(ownerId);

        if (latest.isEmpty()) {
            return new CareerTargetsView(false, null, List.of(), null);
        }

        List<RankedRoleTarget> ranked = scoringEngine.rankRoles(latest.get(), profile.headline(), limit);
        RankedRoleTarget selected = ranked.stream()
            .filter(r -> requestedRole != null && !requestedRole.isBlank() && r.roleTitle().equalsIgnoreCase(requestedRole.strip()))
            .findFirst()
            .orElse(ranked.isEmpty() ? null : ranked.get(0));

        return new CareerTargetsView(
            true,
            selected != null ? selected.roleTitle() : null,
            ranked,
            selected
        );
    }

    @Transactional
    public AccountApi.Profile selectPrimaryTargetRole(UUID ownerId, String roleTitle) {
        return accountApi.updateProfile(ownerId, null, null, null, roleTitle, null, null, null);
    }

    public record CareerTargetsView(
        boolean hasAnalysis,
        String selectedRoleTitle,
        List<RankedRoleTarget> rankedRoles,
        RankedRoleTarget selectedRole
    ) {}
}
