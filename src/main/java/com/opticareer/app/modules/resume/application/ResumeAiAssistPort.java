package com.opticareer.app.modules.resume.application;

import com.opticareer.app.modules.resume.domain.ResumeBuilderAssistantEngine.ImprovedBullet;
import com.opticareer.app.modules.resume.domain.ResumeBuilderAssistantEngine.SummaryOption;
import com.opticareer.app.modules.resume.domain.ResumeContent;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Provider-agnostic AI enhancement port for premium Resume Builder features
 * (Quick Tailor rewrite, bullet improvement, and summary generation).
 * Implementations must strictly preserve candidate facts and fail open to deterministic output.
 */
public interface ResumeAiAssistPort {

    Optional<TailoredAiPatch> enhanceQuickTailor(
        UUID ownerId,
        UUID referenceId,
        ResumeContent baselineTailored,
        String targetRole,
        String jobDescription
    );

    Optional<List<ImprovedBullet>> improveBulletsWithAi(
        UUID ownerId,
        List<String> bullets,
        String contextTitle,
        String targetRole
    );

    Optional<List<SummaryOption>> generateSummariesWithAi(
        UUID ownerId,
        ResumeContent content,
        String targetRole,
        String level
    );

    record TailoredAiPatch(
        String targetedSummary,
        List<String> prioritizedCoreSkills,
        List<ExperienceBulletGroup> refinedExperienceBullets,
        String summaryChangeNote
    ) {}

    record ExperienceBulletGroup(
        int index,
        List<String> bullets
    ) {}
}
