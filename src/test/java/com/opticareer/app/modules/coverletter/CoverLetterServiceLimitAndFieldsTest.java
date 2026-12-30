package com.opticareer.app.modules.coverletter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.opticareer.app.modules.account.AccountApi;
import com.opticareer.app.modules.analysis.AnalysisApi;
import com.opticareer.app.modules.analysis.parsing.DocumentParserService;
import com.opticareer.app.modules.coverletter.application.CoverLetterAiAssistPort;
import com.opticareer.app.modules.coverletter.application.CoverLetterService;
import com.opticareer.app.modules.coverletter.application.CoverLetterService.*;
import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
import com.opticareer.app.modules.coverletter.domain.CoverLetterDocumentMapper;
import com.opticareer.app.modules.coverletter.domain.CoverLetterGeneratorEngine;
import com.opticareer.app.modules.coverletter.infrastructure.persistence.*;
import com.opticareer.app.modules.coverletter.rendering.DocxCoverLetterRenderer;
import com.opticareer.app.modules.coverletter.rendering.PdfCoverLetterRenderer;
import com.opticareer.app.modules.identity.IdentityApi;
import com.opticareer.app.modules.resume.domain.ResumeContentDocumentMapper;
import com.opticareer.app.modules.resume.infrastructure.persistence.ResumeJpaRepository;
import com.opticareer.app.platform.json.Json;
import com.opticareer.app.shared.error.DomainException;
import com.opticareer.app.shared.error.ErrorCode;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class CoverLetterServiceLimitAndFieldsTest {

    private CoverLetterJpaRepository coverLetterRepo;
    private CoverLetterVersionJpaRepository versionRepo;
    private CoverLetterExportJpaRepository exportRepo;
    private CoverLetterAiAssistPort aiPort;
    private CoverLetterService service;

    @BeforeEach
    void setUp() {
        CoverLetterTemplateJpaRepository templateRepo = mock(CoverLetterTemplateJpaRepository.class);
        coverLetterRepo = mock(CoverLetterJpaRepository.class);
        versionRepo = mock(CoverLetterVersionJpaRepository.class);
        exportRepo = mock(CoverLetterExportJpaRepository.class);
        ResumeJpaRepository resumeRepo = mock(ResumeJpaRepository.class);
        AnalysisApi analysisApi = mock(AnalysisApi.class);
        AccountApi accountApi = mock(AccountApi.class);
        IdentityApi identityApi = mock(IdentityApi.class);
        aiPort = mock(CoverLetterAiAssistPort.class);

        when(aiPort.generateCoverLetterBody(any(), any(), any(), any(), any(), any(), any(), any(), any()))
            .thenReturn(Optional.empty());
        when(aiPort.improveOldCoverLetter(any(), any(), any(), any(), any(), any(), any(), any(), any()))
            .thenReturn(Optional.empty());
        when(coverLetterRepo.saveAndFlush(any(CoverLetterEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(coverLetterRepo.save(any(CoverLetterEntity.class))).thenAnswer(inv -> inv.getArgument(0));
        when(versionRepo.save(any(CoverLetterVersionEntity.class))).thenAnswer(inv -> inv.getArgument(0));

        service = new CoverLetterService(
            templateRepo, coverLetterRepo, versionRepo, exportRepo, resumeRepo,
            analysisApi, accountApi, identityApi, new DocumentParserService(),
            new ResumeContentDocumentMapper(), new CoverLetterDocumentMapper(),
            new CoverLetterGeneratorEngine(), aiPort,
            new PdfCoverLetterRenderer(), new DocxCoverLetterRenderer(),
            new Json(new ObjectMapper())
        );
    }

    @Test
    void enforcesMaxTenCoverLettersOnCreateGenerateImportAndImprove() {
        UUID owner = UUID.randomUUID();
        when(coverLetterRepo.countByUserIdAndDeletedAtIsNull(owner)).thenReturn(10L);

        assertThatThrownBy(() -> service.createCoverLetter(owner, new CreateCoverLetterCommand(
            null, "MODERN_PROFESSIONAL", "DevOps Engineer", "AWS, Docker", null, null, false, null, "Acme", "Austin, TX"
        )))
            .isInstanceOf(DomainException.class)
            .satisfies(ex -> {
                DomainException de = (DomainException) ex;
                assertThat(de.code()).isEqualTo(ErrorCode.PLAN_LIMIT_REACHED);
                assertThat(de.getMessage()).isEqualTo(CoverLetterService.MAX_COVER_LETTERS_MESSAGE);
            });

        assertThatThrownBy(() -> service.generateFromScratchOrResume(owner, new GenerateCoverLetterCommand(
            null, "MODERN_PROFESSIONAL", "DevOps Engineer", "AWS, Docker", null,
            null, "Acme", "Austin, TX", "Hiring Manager", "PROFESSIONAL", null, null, null, null, null
        )))
            .isInstanceOf(DomainException.class)
            .extracting(e -> ((DomainException) e).code())
            .isEqualTo(ErrorCode.PLAN_LIMIT_REACHED);

        assertThatThrownBy(() -> service.importOldLetter(owner, new ImportCoverLetterCommand(
            null, "MODERN_PROFESSIONAL", "DevOps Engineer", "AWS", null,
            null, null, null, null, "Dear Hiring Manager,\n\nI love DevOps.\n\nSincerely,\nJane"
        )))
            .isInstanceOf(DomainException.class)
            .extracting(e -> ((DomainException) e).code())
            .isEqualTo(ErrorCode.PLAN_LIMIT_REACHED);

        assertThatThrownBy(() -> service.improveOldLetter(owner, new ImproveCoverLetterCommand(
            null, "MODERN_PROFESSIONAL", "DevOps Engineer", "AWS", null,
            null, "Acme", null, "PROFESSIONAL", null, null, null, null,
            "Dear Hiring Manager,\n\nI want the job.\n\nSincerely,\nJane",
            null, null, null, null, null
        )))
            .isInstanceOf(DomainException.class)
            .extracting(e -> ((DomainException) e).code())
            .isEqualTo(ErrorCode.PLAN_LIMIT_REACHED);
    }

    @Test
    void allowsUpdatingExistingCoverLetterWhenAtTenOfTenAndPersistsStructuredCompanyFields() {
        UUID owner = UUID.randomUUID();
        UUID letterId = UUID.randomUUID();
        when(coverLetterRepo.countByUserIdAndDeletedAtIsNull(owner)).thenReturn(10L);

        CoverLetterEntity existing = new CoverLetterEntity();
        existing.setId(letterId);
        existing.setUserId(owner);
        existing.setTitle("Old Title");
        existing.setType("SCRATCH");
        existing.setStatus("DRAFT");
        existing.setTemplateCode("MODERN_PROFESSIONAL");
        existing.setCurrentVersionId(UUID.randomUUID());
        existing.setCurrentContent(CoverLetterContent.empty());
        when(coverLetterRepo.findByIdAndUserIdAndDeletedAtIsNull(letterId, owner)).thenReturn(Optional.of(existing));
        when(versionRepo.findTopByCoverLetterIdOrderByNumberDesc(letterId)).thenReturn(Optional.empty());

        CoverLetterDetailView updated = service.updateCoverLetter(owner, letterId, new UpdateCoverLetterCommand(
            "DevOps Engineer — Faraday Future", null, "READY", "DevOps Engineer", "AWS, Kubernetes", null,
            null, false, null, "Faraday Future", "18455 S. Figueroa St, Gardena, CA 90248",
            "The Company: Faraday Future (FFAI) is a California-based mobility company."
        ));

        assertThat(updated.status()).isEqualTo("READY");
        assertThat(updated.title()).isEqualTo("DevOps Engineer — Faraday Future");
        assertThat(updated.content().companyName()).isEqualTo("Faraday Future");
        assertThat(updated.content().companyAddress()).isEqualTo("18455 S. Figueroa St, Gardena, CA 90248");
        assertThat(updated.content().companyDetails()).doesNotContain("The Company:");
    }

    @Test
    void generateUsesConciseTitleAndSanitizesAiOutputBeforeSaving() {
        UUID owner = UUID.randomUUID();
        when(coverLetterRepo.countByUserIdAndDeletedAtIsNull(owner)).thenReturn(2L);

        String rawBlurb = "The Company: Faraday Future (FFAI) is a California-based global shared intelligent electric mobility ecosystem company.";
        when(aiPort.generateCoverLetterBody(any(), any(), any(), any(), any(), any(), any(), any(), any()))
            .thenReturn(Optional.of(new CoverLetterAiAssistPort.GeneratedLetterBody(
                "Dear Hiring Manager,",
                "I am eager to contribute to The Company: Faraday Future (FFAI) is a California-based global shared intelligent electric mobility ecosystem company.\n\n"
                    + "I \u2981 Directed cloud infrastructure migrations for multinational clients, and. Additionally, I built the the CI/CD pipeline with AWS and Kubernetes.\n\n"
                    + "Thank you for considering my application for this role.",
                "Sincerely,",
                "Mapped AWS & Kubernetes requirements."
            )));

        GenerateCoverLetterView result = service.generateFromScratchOrResume(owner, new GenerateCoverLetterCommand(
            null, "MODERN_PROFESSIONAL", "Senior DevOps Engineer",
            "Build CI/CD pipelines and manage AWS & Kubernetes infrastructure.",
            null, rawBlurb, "Faraday Future", "Gardena, CA", "Hiring Manager", "PROFESSIONAL",
            null, null, null, null, null
        ));

        assertThat(result.aiEnhanced()).isTrue();
        assertThat(result.coverLetter().title()).isEqualTo("Senior DevOps Engineer \u2014 Faraday Future");
        assertThat(result.coverLetter().title().length()).isLessThanOrEqualTo(60);
        assertThat(result.coverLetter().content().companyName()).isEqualTo("Faraday Future");
        assertThat(result.coverLetter().content().companyAddress()).isEqualTo("Gardena, CA");
        assertThat(result.coverLetter().content().coverBody()).doesNotContain("The Company:");
        assertThat(result.coverLetter().content().coverBody()).doesNotContain("\u2981");
        assertThat(result.coverLetter().content().coverBody()).doesNotContain(", and.");
        assertThat(result.coverLetter().content().coverBody()).doesNotContain("the the");
        assertThat(result.coverLetter().template().layoutConfig())
            .containsEntry("fontFamily", "Calibri")
            .containsEntry("nameFontSizePt", 22f)
            .containsEntry("contactFontSizePt", 10f)
            .containsEntry("bodyFontSizePt", 11f)
            .containsEntry("lineSpacing", 1.15f)
            .containsEntry("paragraphSpacingPt", 8f)
            .containsEntry("marginPt", 72f)
            .containsEntry("pageSize", "LETTER")
            .containsEntry("maxPages", 1);
    }
}
