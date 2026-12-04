package com.opticareer.app.modules.careertarget;

import static org.assertj.core.api.Assertions.assertThat;

import com.opticareer.app.modules.analysis.AnalysisApi.CompletedAnalysisSnapshot;
import com.opticareer.app.modules.careertarget.domain.CareerTargetScoringEngine;
import com.opticareer.app.modules.careertarget.domain.CareerTargetScoringEngine.RankedRoleTarget;
import com.opticareer.app.modules.skillgap.domain.SkillGapMatrixEngine;
import com.opticareer.app.modules.skillgap.domain.SkillGapMatrixEngine.SkillGapAnalysisReport;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CareerTargetAndSkillGapTest {

    private final CareerTargetScoringEngine careerTargetEngine = new CareerTargetScoringEngine();
    private final SkillGapMatrixEngine skillGapEngine = new SkillGapMatrixEngine();

    private static CompletedAnalysisSnapshot sampleSnapshot() {
        return new CompletedAnalysisSnapshot(
            UUID.randomUUID(),
            UUID.randomUUID(),
            "Emran_Resume.pdf",
            "DevOps Engineer",
            88,
            96,
            84,
            85,
            82,
            List.of("Strong AWS & Kubernetes experience"),
            List.of("Consider adding GCP experience"),
            List.of("AWS", "Docker", "Kubernetes", "Terraform", "Linux", "IAM", "CI/CD"),
            List.of("GCP"),
            Map.of(),
            Map.of(),
            "DevOps Engineer with AWS, Docker, Kubernetes, Terraform, Linux, IAM, CI/CD, Bash, Git, Jenkins.",
            false,
            false,
            Instant.now()
        );
    }

    @Test
    void careerTargetScoringRanksDevOpsAndCloudRolesWithMarketIntelligenceAndTopStates() {
        CompletedAnalysisSnapshot snapshot = sampleSnapshot();
        List<RankedRoleTarget> ranked = careerTargetEngine.rankRoles(snapshot, "DevOps Engineer", 5);

        assertThat(ranked).hasSize(5);
        assertThat(ranked.get(0).roleTitle()).isEqualTo("DevOps Engineer");
        assertThat(ranked.get(0).matchPercentage()).isGreaterThanOrEqualTo(75);
        assertThat(ranked.get(0).salaryLabel()).isEqualTo("$108k");
        assertThat(ranked.get(0).internationalSignals()).isNotEmpty();
        assertThat(ranked.get(0).topStates()).hasSize(4);
        assertThat(ranked.get(0).topStates().get(0).state()).isEqualTo("California");
    }

    @Test
    void skillGapMatrixComputesPriorityActionsRoadmapAndProjectedImpact() {
        CompletedAnalysisSnapshot snapshot = sampleSnapshot();
        List<RankedRoleTarget> ranked = careerTargetEngine.rankRoles(snapshot, "Cloud Engineer", 5);
        RankedRoleTarget cloudRole = ranked.stream()
            .filter(r -> "Cloud Engineer".equals(r.roleTitle()))
            .findFirst()
            .orElseThrow();

        SkillGapAnalysisReport report = skillGapEngine.analyze(snapshot, cloudRole, ranked);

        assertThat(report.hasAnalysis()).isTrue();
        assertThat(report.atsScore()).isEqualTo(96);
        assertThat(report.atsLabel()).isEqualTo("Strong");
        assertThat(report.missingRequired()).contains("GCP");
        assertThat(report.priorityActions()).isNotEmpty();
        assertThat(report.learningRoadmap()).isNotEmpty();
        assertThat(report.strengths()).anyMatch(s -> s.contains("AWS"));
        assertThat(report.keyIssues()).anyMatch(s -> s.contains("GCP"));
        assertThat(report.projectedImpact()).anyMatch(p -> p.label().equals("GCP") && p.impactLabel().contains("ATS"));
    }
}
