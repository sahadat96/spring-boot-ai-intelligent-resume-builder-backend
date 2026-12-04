package com.opticareer.app.modules.skillgap.domain;

import com.opticareer.app.modules.analysis.AnalysisApi.CompletedAnalysisSnapshot;
import com.opticareer.app.modules.careertarget.domain.CareerTargetScoringEngine.RankedRoleTarget;
import java.util.*;
import org.springframework.stereotype.Component;

/**
 * Algorithmic Skill Gap & Impact-Lift Matrix Engine:
 * computes priority actions, learning roadmap with effort estimates, verified strengths,
 * key recruiter-filter issues, weaknesses, projected ATS lift bars, and missing required/bonus skills.
 */
@Component
public class SkillGapMatrixEngine {

    public record PriorityAction(
        int rank,
        String skill,
        String title,
        String subtitle,
        int impactLiftPct
    ) {}

    public record LearningStep(
        String skill,
        String title,
        String durationLabel,
        String tier
    ) {}

    public record ProjectedImpactItem(
        String label,
        String impactLabel,
        int progressPct
    ) {}

    public record SkillGapAnalysisReport(
        boolean hasAnalysis,
        UUID latestAnalysisId,
        String targetRole,
        int atsScore,
        String atsLabel,
        String atsSummary,
        int matchPercentage,
        List<String> matchedSkills,
        List<String> missingSkills,
        List<String> missingRequired,
        List<String> missingBonus,
        List<PriorityAction> priorityActions,
        List<LearningStep> learningRoadmap,
        List<String> strengths,
        List<String> keyIssues,
        List<String> weaknesses,
        List<ProjectedImpactItem> projectedImpact,
        List<RankedRoleTarget> roleComparisons
    ) {}

    private static final Map<String, Integer> SKILL_IMPACT_WEIGHTS = Map.ofEntries(
        Map.entry("kubernetes", 16),
        Map.entry("terraform", 15),
        Map.entry("aws", 16),
        Map.entry("gcp", 15),
        Map.entry("azure", 14),
        Map.entry("docker", 14),
        Map.entry("ci/cd", 13),
        Map.entry("linux", 12),
        Map.entry("iam", 11),
        Map.entry("python", 14),
        Map.entry("java", 14),
        Map.entry("spring boot", 15),
        Map.entry("postgresql", 12),
        Map.entry("react", 14),
        Map.entry("typescript", 13),
        Map.entry("prometheus", 11),
        Map.entry("grafana", 10)
    );

    private static final Map<String, String> LEARNING_DURATION = Map.ofEntries(
        Map.entry("gcp", "~1 week"),
        Map.entry("azure", "~1 week"),
        Map.entry("aws", "~2 weeks"),
        Map.entry("kubernetes", "~2 weeks"),
        Map.entry("terraform", "~1 week"),
        Map.entry("docker", "~4 days"),
        Map.entry("ci/cd", "~5 days"),
        Map.entry("prometheus", "~4 days"),
        Map.entry("grafana", "~3 days"),
        Map.entry("iam", "~3 days"),
        Map.entry("networking", "~1 week")
    );

    public SkillGapAnalysisReport analyze(
            CompletedAnalysisSnapshot snapshot,
            RankedRoleTarget selectedRole,
            List<RankedRoleTarget> allRoles) {
        String targetRole = selectedRole != null ? selectedRole.roleTitle() : "Software Engineer";
        int atsScore = snapshot.atsScore();
        String atsLabel = atsScore >= 85 ? "Strong" : (atsScore >= 65 ? "Moderate" : "Needs work");

        List<String> matched = selectedRole != null && !selectedRole.matchedCoreSkills().isEmpty()
            ? selectedRole.matchedCoreSkills()
            : (snapshot.keywords() != null ? snapshot.keywords() : List.of());

        List<String> missingCore = selectedRole != null && !selectedRole.missingCoreSkills().isEmpty()
            ? selectedRole.missingCoreSkills()
            : (snapshot.missingKeywords() != null ? snapshot.missingKeywords() : List.of());

        List<String> missingBonus = snapshot.missingKeywords() != null
            ? snapshot.missingKeywords().stream()
                .filter(k -> missingCore.stream().noneMatch(mc -> mc.equalsIgnoreCase(k)))
                .limit(4)
                .toList()
            : List.of();

        // Rank missing skills by impact weight descending
        List<String> rankedMissing = missingCore.stream()
            .sorted((a, b) -> Integer.compare(impactFor(b), impactFor(a)))
            .toList();

        List<PriorityAction> priorityActions = new ArrayList<>();
        List<LearningStep> roadmap = new ArrayList<>();
        List<String> keyIssues = new ArrayList<>();
        List<String> weaknesses = new ArrayList<>();
        List<ProjectedImpactItem> projectedImpact = new ArrayList<>();

        for (int i = 0; i < rankedMissing.size(); i++) {
            String skill = rankedMissing.get(i);
            int lift = impactFor(skill);
            if (i < 4) {
                priorityActions.add(new PriorityAction(
                    i + 1,
                    skill,
                    "Add " + skill + " experience",
                    i == 0 ? "Highest ATS lift" : "+" + lift + "% ATS match lift",
                    lift
                ));
                roadmap.add(new LearningStep(
                    skill,
                    "Learn " + skill,
                    durationFor(skill) + " • core skill",
                    "core skill"
                ));
                keyIssues.add("No " + skill + " experience mentioned");
                weaknesses.add("Missing " + skill + " for " + targetRole);
            }
            if (i < 3) {
                projectedImpact.add(new ProjectedImpactItem(
                    skill,
                    "+" + lift + "% ATS",
                    Math.min(95, 55 + lift * 2)
                ));
            }
        }

        if (priorityActions.isEmpty()) {
            priorityActions.add(new PriorityAction(
                1, "Keywords", "Quantify impact with metrics", "Strong recruiter visibility", 8
            ));
        }
        projectedImpact.add(new ProjectedImpactItem("Better keywords", "Higher visibility", 88));

        // Verified Strengths
        List<String> strengths = new ArrayList<>();
        for (String m : matched.stream().limit(5).toList()) {
            strengths.add("Verified " + m + " proficiency");
        }
        if (strengths.isEmpty() && snapshot.strengths() != null) {
            strengths.addAll(snapshot.strengths().stream().limit(4).toList());
        }

        // Key issues fallback from analysis areasToImprove if no missing core skills
        if (keyIssues.isEmpty() && snapshot.areasToImprove() != null) {
            keyIssues.addAll(snapshot.areasToImprove().stream().limit(3).toList());
        }

        String atsSummary = rankedMissing.isEmpty()
            ? "Strong ATS alignment for " + targetRole + " with verified core keywords."
            : "Passes basic ATS screening for " + targetRole + ", but missing keywords cap your recruiter visibility. Target 85+.";

        int matchPct = selectedRole != null ? selectedRole.matchPercentage() : snapshot.overallScore();

        return new SkillGapAnalysisReport(
            true,
            snapshot.analysisId(),
            targetRole,
            atsScore,
            atsLabel,
            atsSummary,
            matchPct,
            matched,
            rankedMissing,
            rankedMissing,
            missingBonus,
            priorityActions,
            roadmap,
            strengths,
            keyIssues,
            weaknesses,
            projectedImpact,
            allRoles
        );
    }

    public SkillGapAnalysisReport empty(String role) {
        return new SkillGapAnalysisReport(
            false, null, role != null ? role : "", 0, "Not assessed",
            "Upload and analyze a resume to unlock your Skill Gap & Impact Matrix.",
            0, List.of(), List.of(), List.of(), List.of(),
            List.of(), List.of(), List.of(), List.of(), List.of(), List.of(), List.of()
        );
    }

    private static int impactFor(String skill) {
        if (skill == null) return 10;
        return SKILL_IMPACT_WEIGHTS.getOrDefault(skill.toLowerCase(Locale.ROOT).strip(), 12);
    }

    private static String durationFor(String skill) {
        if (skill == null) return "~1 week";
        return LEARNING_DURATION.getOrDefault(skill.toLowerCase(Locale.ROOT).strip(), "~1 week");
    }
}
