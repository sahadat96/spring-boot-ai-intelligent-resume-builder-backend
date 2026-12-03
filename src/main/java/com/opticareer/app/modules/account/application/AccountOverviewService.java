package com.opticareer.app.modules.account.application;

import com.opticareer.app.modules.account.AccountApi;
import com.opticareer.app.modules.analysis.AnalysisApi;
import com.opticareer.app.modules.analysis.AnalysisApi.CompletedAnalysisSnapshot;
import com.opticareer.app.modules.coverletter.infrastructure.persistence.CoverLetterEntity;
import com.opticareer.app.modules.coverletter.infrastructure.persistence.CoverLetterJpaRepository;
import com.opticareer.app.modules.dashboard.application.PlanInfoPort;
import com.opticareer.app.modules.identity.IdentityApi;
import com.opticareer.app.modules.resume.infrastructure.persistence.ResumeEntity;
import com.opticareer.app.modules.resume.infrastructure.persistence.ResumeJpaRepository;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Aggregates the user's Account Overview screen:
 * Profile header, My Resumes, At a Glance metrics, Career Targets, Skill Snapshot, and Recent Activity.
 */
@Service
public class AccountOverviewService {

    private final AccountApi accountApi;
    private final IdentityApi identityApi;
    private final AnalysisApi analysisApi;
    private final PlanInfoPort planInfoPort;
    private final ResumeJpaRepository resumeRepo;
    private final CoverLetterJpaRepository coverLetterRepo;

    public AccountOverviewService(
            AccountApi accountApi,
            IdentityApi identityApi,
            AnalysisApi analysisApi,
            PlanInfoPort planInfoPort,
            ResumeJpaRepository resumeRepo,
            CoverLetterJpaRepository coverLetterRepo) {
        this.accountApi = accountApi;
        this.identityApi = identityApi;
        this.analysisApi = analysisApi;
        this.planInfoPort = planInfoPort;
        this.resumeRepo = resumeRepo;
        this.coverLetterRepo = coverLetterRepo;
    }

    @Transactional(readOnly = true)
    public AccountOverviewView getAccountOverview(UUID ownerId) {
        AccountApi.Profile profile = accountApi.profile(ownerId);
        String email = "";
        try {
            email = identityApi.user(ownerId).email();
        } catch (Exception ignored) {
        }
        PlanInfoPort.PlanInfo plan = planInfoPort.currentPlan(ownerId);

        List<ResumeEntity> resumes = resumeRepo.findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(ownerId);
        List<CoverLetterEntity> coverLetters = coverLetterRepo.findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(ownerId);
        Optional<CompletedAnalysisSnapshot> latestAnalysis = analysisApi.latestCompletedAnalysis(ownerId);

        // My Resumes
        List<ResumeItemView> myResumes = resumes.stream()
            .limit(10)
            .map(r -> new ResumeItemView(
                r.getId(),
                r.getTitle(),
                r.getTargetRole(),
                r.getAtsScore(),
                r.getStatus(),
                r.updatedAt
            ))
            .toList();

        // At a Glance
        Integer bestScore = resumes.stream()
            .map(ResumeEntity::getAtsScore)
            .filter(Objects::nonNull)
            .max(Integer::compareTo)
            .orElse(latestAnalysis.map(CompletedAnalysisSnapshot::overallScore).orElse(null));

        String atsReadiness = bestScore == null ? "Not assessed"
            : (bestScore >= 80 ? "Strong" : (bestScore >= 60 ? "Moderate" : "Needs work"));

        int skillGapsCount = latestAnalysis
            .map(a -> a.missingKeywords() != null ? a.missingKeywords().size() : 0)
            .orElse(0);

        AtAGlanceView atAGlance = new AtAGlanceView(
            bestScore,
            atsReadiness,
            skillGapsCount,
            plan.label(),
            plan.code()
        );

        // Career Targets (distinct roles from profile headline, resumes, and latest analysis)
        LinkedHashSet<String> targets = new LinkedHashSet<>();
        if (profile.headline() != null && !profile.headline().isBlank()) {
            targets.add(profile.headline().strip());
        }
        for (ResumeEntity r : resumes) {
            if (r.getTargetRole() != null && !r.getTargetRole().isBlank()) {
                targets.add(r.getTargetRole().strip());
            }
            if (r.getCurrentContent() != null && r.getCurrentContent().careerTarget() != null
                && r.getCurrentContent().careerTarget().targetRole() != null
                && !r.getCurrentContent().careerTarget().targetRole().isBlank()) {
                targets.add(r.getCurrentContent().careerTarget().targetRole().strip());
            }
        }
        latestAnalysis.ifPresent(a -> {
            if (a.targetRole() != null && !a.targetRole().isBlank()) {
                targets.add(a.targetRole().strip());
            }
        });

        // Skill Snapshot (top skills from latest resume or analysis)
        LinkedHashSet<String> skills = new LinkedHashSet<>();
        if (!resumes.isEmpty() && resumes.get(0).getCurrentContent() != null
            && resumes.get(0).getCurrentContent().skills() != null) {
            var s = resumes.get(0).getCurrentContent().skills();
            if (s.coreSkills() != null) skills.addAll(s.coreSkills());
            if (s.skillCategories() != null) {
                s.skillCategories().forEach(cat -> {
                    for (String item : cat.items().split("[,;]")) {
                        String t = item.strip();
                        if (!t.isBlank() && skills.size() < 12) skills.add(t);
                    }
                });
            }
        }
        latestAnalysis.ifPresent(a -> {
            if (a.keywords() != null) {
                for (String k : a.keywords()) {
                    if (skills.size() < 12) skills.add(k);
                }
            }
        });

        // Recent Activity (sorted newest first)
        List<ActivityItemView> activity = new ArrayList<>();
        latestAnalysis.ifPresent(a -> activity.add(new ActivityItemView(
            "ANALYSIS",
            "Analyzed " + (a.targetRole() != null && !a.targetRole().isBlank() ? a.targetRole() : "your") + " resume",
            a.analyzedAt()
        )));
        for (CoverLetterEntity cl : coverLetters.stream().limit(3).toList()) {
            activity.add(new ActivityItemView(
                "COVER_LETTER",
                "Generated cover letter: " + cl.getTitle(),
                cl.updatedAt
            ));
        }
        for (ResumeEntity r : resumes.stream().limit(3).toList()) {
            activity.add(new ActivityItemView(
                "RESUME",
                "Updated resume: " + r.getTitle(),
                r.updatedAt
            ));
        }
        activity.sort((a, b) -> {
            if (a.occurredAt() == null && b.occurredAt() == null) return 0;
            if (a.occurredAt() == null) return 1;
            if (b.occurredAt() == null) return -1;
            return b.occurredAt().compareTo(a.occurredAt());
        });

        ProfileHeaderView header = new ProfileHeaderView(
            profile.userId(),
            profile.fullName(),
            profile.firstName(),
            profile.lastName(),
            email,
            profile.headline(),
            profile.about(),
            profile.country(),
            profile.visaStatus(),
            resumes.size(),
            coverLetters.size()
        );

        return new AccountOverviewView(
            header,
            myResumes,
            atAGlance,
            List.copyOf(targets),
            skills.stream().limit(12).toList(),
            activity.stream().limit(6).toList()
        );
    }

    public record ProfileHeaderView(
        UUID userId,
        String fullName,
        String firstName,
        String lastName,
        String email,
        String headline,
        String about,
        String country,
        String visaStatus,
        int resumeCount,
        int coverLetterCount
    ) {}

    public record ResumeItemView(
        UUID id,
        String title,
        String targetRole,
        Integer atsScore,
        String status,
        Instant updatedAt
    ) {}

    public record AtAGlanceView(
        Integer resumeStrength,
        String atsReadiness,
        int skillGapsCount,
        String planName,
        String planCode
    ) {}

    public record ActivityItemView(
        String type,
        String title,
        Instant occurredAt
    ) {}

    public record AccountOverviewView(
        ProfileHeaderView profile,
        List<ResumeItemView> myResumes,
        AtAGlanceView atAGlance,
        List<String> careerTargets,
        List<String> skillSnapshot,
        List<ActivityItemView> recentActivity
    ) {}
}
