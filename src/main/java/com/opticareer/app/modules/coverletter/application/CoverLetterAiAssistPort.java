package com.opticareer.app.modules.coverletter.application;

import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
import com.opticareer.app.modules.resume.domain.ResumeContent;
import java.util.Optional;
import java.util.UUID;

/**
 * Port for optional AI-assisted Cover Letter drafting and rewriting.
 * Implementations must never fabricate employers, degrees, or metrics absent from user data
 * and must pass ONLY clean {@code companyName} (never raw blurbs) as the employer label.
 */
public interface CoverLetterAiAssistPort {

    Optional<GeneratedLetterBody> generateCoverLetterBody(
        UUID ownerId,
        UUID referenceId,
        CoverLetterContent currentContent,
        ResumeContent optionalResume,
        String targetRole,
        String jobDescription,
        String companyName,
        String rawCompanyContext,
        String tone
    );

    Optional<GeneratedLetterBody> improveOldCoverLetter(
        UUID ownerId,
        UUID referenceId,
        CoverLetterContent oldContent,
        ResumeContent optionalResume,
        String targetRole,
        String jobDescription,
        String companyName,
        String rawCompanyContext,
        String tone
    );

    record GeneratedLetterBody(
        String salutation,
        String coverBody,
        String closing,
        String changeSummary
    ) {}
}
