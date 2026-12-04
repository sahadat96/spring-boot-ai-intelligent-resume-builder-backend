package com.opticareer.app.modules.skillgap.application;

import com.opticareer.app.modules.account.AccountApi;
import com.opticareer.app.modules.analysis.AnalysisApi;
import com.opticareer.app.modules.analysis.AnalysisApi.CompletedAnalysisSnapshot;
import com.opticareer.app.modules.careertarget.domain.CareerTargetScoringEngine;
import com.opticareer.app.modules.careertarget.domain.CareerTargetScoringEngine.RankedRoleTarget;
import com.opticareer.app.modules.skillgap.domain.SkillGapMatrixEngine;
import com.opticareer.app.modules.skillgap.domain.SkillGapMatrixEngine.SkillGapAnalysisReport;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SkillGapService {

    private final AnalysisApi analysisApi;
    private final AccountApi accountApi;
    private final CareerTargetScoringEngine careerTargetEngine;
    private final SkillGapMatrixEngine skillGapEngine;

    public SkillGapService(
            AnalysisApi analysisApi,
            AccountApi accountApi,
            CareerTargetScoringEngine careerTargetEngine,
            SkillGapMatrixEngine skillGapEngine) {
        this.analysisApi = analysisApi;
        this.accountApi = accountApi;
        this.careerTargetEngine = careerTargetEngine;
        this.skillGapEngine = skillGapEngine;
    }

    @Transactional(readOnly = true)
    public SkillGapAnalysisReport getSkillGap(UUID ownerId, String requestedRole) {
        AccountApi.Profile profile = accountApi.profile(ownerId);
        Optional<CompletedAnalysisSnapshot> latest = analysisApi.latestCompletedAnalysis(ownerId);
        if (latest.isEmpty()) {
            return skillGapEngine.empty(requestedRole);
        }

        CompletedAnalysisSnapshot snapshot = latest.get();
        List<RankedRoleTarget> rankedRoles = careerTargetEngine.rankRoles(snapshot, profile.headline(), 8);
        RankedRoleTarget selected = rankedRoles.stream()
            .filter(r -> requestedRole != null && !requestedRole.isBlank() && r.roleTitle().equalsIgnoreCase(requestedRole.strip()))
            .findFirst()
            .orElse(rankedRoles.isEmpty() ? null : rankedRoles.get(0));

        return skillGapEngine.analyze(snapshot, selected, rankedRoles);
    }
}
