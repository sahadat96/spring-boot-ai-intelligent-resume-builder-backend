package com.opticareer.app.modules.coverletter.application;

import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
import com.opticareer.app.modules.resume.domain.ResumeContent;
import java.util.Optional;
import java.util.UUID;

/**
 * Port for optional AI-assisted Cover Letter drafting and rewriting.
 * Implementations must never fabricate employers, degrees, or metrics absent from user data.
 */
public interface CoverLetterAiAssistPort {

    Optional<GeneratedLetterBody> generateCoverLetterBody(
        UUID ownerId,
        UUID referenceId,
        CoverLetterContent currentContent,
        ResumeContent optionalResume,
        String targetRole,
        String jobDescription,
        String companyDetails,
        String tone
    );

    Optional<GeneratedLetterBody> improveOldCoverLetter(
        UUID ownerId,
        UUID referenceId,
        CoverLetterContent oldContent,
        ResumeContent optionalResume,
        String targetRole,
        String jobDescription,
        String companyDetails,
        String tone
    );

    record GeneratedLetterBody(
        String salutation,
        String coverBody,
        String closing,
        String changeSummary
    ) {}
}
