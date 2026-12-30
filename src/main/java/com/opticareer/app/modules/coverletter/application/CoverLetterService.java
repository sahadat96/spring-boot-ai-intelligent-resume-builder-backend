package com.opticareer.app.modules.coverletter.application;

import com.opticareer.app.modules.account.AccountApi;
import com.opticareer.app.modules.analysis.AnalysisApi;
import com.opticareer.app.modules.analysis.AnalysisApi.UploadedFileData;
import com.opticareer.app.modules.analysis.domain.ParsedDocument;
import com.opticareer.app.modules.analysis.parsing.DocumentParserService;
import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
import com.opticareer.app.modules.coverletter.domain.CoverLetterDocumentMapper;
import com.opticareer.app.modules.coverletter.domain.CoverLetterGeneratorEngine;
import com.opticareer.app.modules.coverletter.domain.CoverLetterGeneratorEngine.CoverLetterScoreResult;
import com.opticareer.app.modules.coverletter.domain.CoverLetterGeneratorEngine.ImproveOutcome;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog.CoverLetterTemplateDefinition;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTextSanitizer;
import com.opticareer.app.modules.coverletter.infrastructure.persistence.*;
import com.opticareer.app.modules.coverletter.rendering.DocxCoverLetterRenderer;
import com.opticareer.app.modules.coverletter.rendering.PdfCoverLetterRenderer;
import com.opticareer.app.modules.identity.IdentityApi;
import com.opticareer.app.modules.resume.domain.ResumeChangeLogItem;
import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.modules.resume.domain.ResumeContentDocumentMapper;
import com.opticareer.app.modules.resume.infrastructure.persistence.ResumeEntity;
import com.opticareer.app.modules.resume.infrastructure.persistence.ResumeJpaRepository;
import com.opticareer.app.platform.json.Json;
import com.opticareer.app.platform.privacy.DataParticipant;
import com.opticareer.app.shared.error.DomainException;
import com.opticareer.app.shared.error.ErrorCode;
import com.opticareer.app.shared.id.UuidV7;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Core orchestration service for OptiCareer's Cover Letter Engine:
 * template discovery, guided authoring with immutable versioning, AI/deterministic generation
 * from scratch or resume, importing & rewriting old cover letters, live ATS scoring, and PDF/DOCX export.
 */
@Service
public class CoverLetterService implements DataParticipant {

    public static final int MAX_COVER_LETTERS_PER_USER = 10;
    public static final String MAX_COVER_LETTERS_MESSAGE =
        "Maximum of 10 saved cover letters reached. Delete an older cover letter to create a new one.";

    private static final String MIME_PDF = "application/pdf";
    private static final String MIME_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    private final CoverLetterTemplateJpaRepository templateRepo;
    private final CoverLetterJpaRepository coverLetterRepo;
    private final CoverLetterVersionJpaRepository versionRepo;
    private final CoverLetterExportJpaRepository exportRepo;
    private final ResumeJpaRepository resumeRepo;
    private final AnalysisApi analysisApi;
    private final AccountApi accountApi;
    private final IdentityApi identityApi;
    private final DocumentParserService parser;
    private final ResumeContentDocumentMapper resumeMapper;
    private final CoverLetterDocumentMapper coverLetterMapper;
    private final CoverLetterGeneratorEngine generatorEngine;
    private final CoverLetterAiAssistPort aiAssistPort;
    private final PdfCoverLetterRenderer pdfRenderer;
    private final DocxCoverLetterRenderer docxRenderer;
    private final Json json;

    public CoverLetterService(
            CoverLetterTemplateJpaRepository templateRepo,
            CoverLetterJpaRepository coverLetterRepo,
            CoverLetterVersionJpaRepository versionRepo,
            CoverLetterExportJpaRepository exportRepo,
            ResumeJpaRepository resumeRepo,
            AnalysisApi analysisApi,
            AccountApi accountApi,
            IdentityApi identityApi,
            DocumentParserService parser,
            ResumeContentDocumentMapper resumeMapper,
            CoverLetterDocumentMapper coverLetterMapper,
            CoverLetterGeneratorEngine generatorEngine,
            CoverLetterAiAssistPort aiAssistPort,
            PdfCoverLetterRenderer pdfRenderer,
            DocxCoverLetterRenderer docxRenderer,
            Json json) {
        this.templateRepo = templateRepo;
        this.coverLetterRepo = coverLetterRepo;
        this.versionRepo = versionRepo;
        this.exportRepo = exportRepo;
        this.resumeRepo = resumeRepo;
        this.analysisApi = analysisApi;
        this.accountApi = accountApi;
        this.identityApi = identityApi;
        this.parser = parser;
        this.resumeMapper = resumeMapper;
        this.coverLetterMapper = coverLetterMapper;
        this.generatorEngine = generatorEngine;
        this.aiAssistPort = aiAssistPort;
        this.pdfRenderer = pdfRenderer;
        this.docxRenderer = docxRenderer;
        this.json = json;
    }

    // --- Templates ---

    @Transactional(readOnly = true)
    public List<TemplateView> listTemplates() {
        List<CoverLetterTemplateEntity> rows = templateRepo.findByActiveTrueOrderBySortOrderAscNameAsc();
        if (rows.isEmpty()) {
            return CoverLetterTemplateCatalog.TEMPLATES.stream()
                .map(t -> toTemplateView(t, null))
                .toList();
        }
        return rows.stream()
            .map(row -> {
                CoverLetterTemplateDefinition def = CoverLetterTemplateCatalog.resolveOrDefault(row.getCode());
                CoverLetterTemplateDefinition merged = new CoverLetterTemplateDefinition(
                    row.getCode(),
                    row.getName(),
                    row.getBadge(),
                    row.getTagline().isBlank() ? def.tagline() : row.getTagline(),
                    row.getDescription().isBlank() ? def.description() : row.getDescription(),
                    row.getCategory(),
                    row.isSupportsAts(),
                    row.isPremiumOnly(),
                    row.getSortOrder(),
                    def.style()
                );
                return toTemplateView(merged, row.getPreviewConfig());
            })
            .toList();
    }

    @Transactional(readOnly = true)
    public TemplateView getTemplate(String code) {
        CoverLetterTemplateDefinition def = CoverLetterTemplateCatalog.find(code)
            .orElseThrow(() -> DomainException.invalid("Unknown cover letter template code: " + code));
        return toTemplateView(def, null);
    }

    public String renderTemplatePreviewSvg(String code) {
        CoverLetterTemplateDefinition def = CoverLetterTemplateCatalog.resolveOrDefault(code);
        return CoverLetterTemplateCatalog.renderPreviewSvg(def);
    }

    // --- CRUD & Versioning ---

    @Transactional(readOnly = true)
    public List<CoverLetterSummaryView> listCoverLetters(UUID ownerId) {
        return coverLetterRepo.findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(ownerId).stream()
            .map(this::toSummaryView)
            .toList();
    }

    @Transactional(readOnly = true)
    public CoverLetterDetailView getCoverLetter(UUID ownerId, UUID id) {
        CoverLetterEntity entity = requireOwned(ownerId, id);
        CoverLetterTemplateDefinition tpl = CoverLetterTemplateCatalog.resolveOrDefault(entity.getTemplateCode());
        CoverLetterContent content = entity.getCurrentContent() != null ? entity.getCurrentContent().normalized() : CoverLetterContent.empty();
        CoverLetterScoreResult score = generatorEngine.scoreCoverLetter(content, entity.getTargetRole(), entity.getTargetJobDescription());
        int versionNum = versionRepo.findTopByCoverLetterIdOrderByNumberDesc(id)
            .map(CoverLetterVersionEntity::getNumber)
            .orElse(1);
        return toDetailView(entity, tpl, score, versionNum);
    }

    @Transactional
    public CoverLetterDetailView createCoverLetter(UUID ownerId, CreateCoverLetterCommand cmd) {
        enforceCoverLetterLimit(ownerId);
        CoverLetterTemplateDefinition tpl = requireValidTemplate(cmd.templateCode());
        CoverLetterContent content = cmd.content() != null ? cmd.content().normalized() : CoverLetterContent.empty();
        if (Boolean.TRUE.equals(cmd.prefillFromAccount())) {
            content = prefillFromAccount(ownerId, content);
        }
        String mergedName = !isBlank(cmd.companyName()) ? cmd.companyName() : content.companyName();
        String mergedAddress = !isBlank(cmd.companyAddress()) ? cmd.companyAddress() : content.companyAddress();
        String mergedDetails = !isBlank(cmd.companyDetails()) ? cmd.companyDetails() : content.companyDetails();
        content = content.withCompany(mergedName, mergedAddress, mergedDetails);

        CoverLetterScoreResult score = generatorEngine.scoreCoverLetter(content, cmd.targetRole(), cmd.jobDescription());
        UUID id = UuidV7.next();
        UUID v1Id = UuidV7.next();
        String cleanRole = CoverLetterTextSanitizer.cleanRoleTitle(cmd.targetRole(), cmd.jobDescription(), null);
        String finalTitle = CoverLetterTextSanitizer.sanitizeProvidedTitle(
            cmd.title(), cleanRole, content.resolvedCompanyName(), "Untitled Cover Letter"
        );

        CoverLetterEntity entity = new CoverLetterEntity();
        entity.setId(id);
        entity.setUserId(ownerId);
        entity.setTitle(truncate(finalTitle, 150));
        entity.setType("SCRATCH");
        entity.setStatus("DRAFT");
        entity.setTemplateCode(tpl.code());
        entity.setCurrentVersionId(v1Id);
        entity.setCurrentContent(content);
        entity.setSchemaVersion(1);
        entity.setTargetRole(truncateNullable(cmd.targetRole(), 150));
        entity.setTargetJobDescription(cmd.jobDescription());
        entity.setTargetJobUrl(truncateNullable(cmd.jobLink(), 500));
        entity.setAtsScore(score.atsScore());
        entity.setLastAnalyzedAt(Instant.now());
        entity.setAiChangeLog(List.of());
        coverLetterRepo.saveAndFlush(entity);

        versionRepo.save(createVersionEntity(v1Id, id, 1, content, "CREATED", ownerId));
        return toDetailView(entity, tpl, score, 1);
    }

    @Transactional
    public CoverLetterDetailView updateCoverLetter(UUID ownerId, UUID id, UpdateCoverLetterCommand cmd) {
        CoverLetterEntity entity = requireOwned(ownerId, id);
        if (cmd.templateCode() != null && !cmd.templateCode().isBlank()) {
            entity.setTemplateCode(requireValidTemplate(cmd.templateCode()).code());
        }
        if (cmd.status() != null && !cmd.status().isBlank()) {
            String normalizedStatus = cmd.status().strip().toUpperCase(Locale.ROOT);
            if (!Set.of("DRAFT", "READY", "ARCHIVED").contains(normalizedStatus)) {
                throw DomainException.invalid("Unsupported cover letter status: " + cmd.status());
            }
            entity.setStatus(normalizedStatus);
        }
        if (cmd.targetRole() != null) {
            entity.setTargetRole(truncateNullable(cmd.targetRole(), 150));
        }
        if (cmd.targetJobDescription() != null) {
            entity.setTargetJobDescription(cmd.targetJobDescription());
        }
        if (cmd.targetJobUrl() != null) {
            entity.setTargetJobUrl(truncateNullable(cmd.targetJobUrl(), 500));
        }

        CoverLetterContent oldContent = entity.getCurrentContent() != null
            ? entity.getCurrentContent().normalized()
            : CoverLetterContent.empty();
        CoverLetterContent newContent = cmd.content() != null ? cmd.content().normalized() : oldContent;
        if (cmd.companyName() != null || cmd.companyAddress() != null || cmd.companyDetails() != null) {
            String nextName = cmd.companyName() != null ? cmd.companyName() : newContent.companyName();
            String nextAddr = cmd.companyAddress() != null ? cmd.companyAddress() : newContent.companyAddress();
            String nextDetails = cmd.companyDetails() != null ? cmd.companyDetails() : newContent.companyDetails();
            newContent = newContent.withCompany(nextName, nextAddr, nextDetails);
        }
        if (cmd.title() != null && !cmd.title().isBlank()) {
            String safeTitle = CoverLetterTextSanitizer.sanitizeProvidedTitle(
                cmd.title(), entity.getTargetRole(), newContent.resolvedCompanyName(), entity.getTitle()
            );
            entity.setTitle(truncate(safeTitle, 150));
        }
        boolean contentChanged = !Objects.equals(oldContent, newContent);

        int latestNum = versionRepo.findTopByCoverLetterIdOrderByNumberDesc(id)
            .map(CoverLetterVersionEntity::getNumber)
            .orElse(1);

        if (contentChanged || Boolean.TRUE.equals(cmd.createVersionSnapshot())) {
            UUID newVerId = UuidV7.next();
            latestNum += 1;
            String reason = !isBlank(cmd.versionReason()) ? truncate(cmd.versionReason().strip(), 20) : "SAVE";
            versionRepo.save(createVersionEntity(newVerId, id, latestNum, newContent, reason, ownerId));
            entity.setCurrentVersionId(newVerId);
            entity.setCurrentContent(newContent);
        }

        CoverLetterScoreResult score = generatorEngine.scoreCoverLetter(
            newContent, entity.getTargetRole(), entity.getTargetJobDescription()
        );
        entity.setAtsScore(score.atsScore());
        entity.setLastAnalyzedAt(Instant.now());
        coverLetterRepo.save(entity);

        CoverLetterTemplateDefinition tpl = CoverLetterTemplateCatalog.resolveOrDefault(entity.getTemplateCode());
        return toDetailView(entity, tpl, score, latestNum);
    }

    @Transactional
    public void deleteCoverLetter(UUID ownerId, UUID id) {
        CoverLetterEntity entity = requireOwned(ownerId, id);
        entity.setDeletedAt(Instant.now());
        coverLetterRepo.save(entity);
    }

    // --- Create New Letter (From Scratch / Resume + JD) ---

    @Transactional
    public GenerateCoverLetterView generateFromScratchOrResume(UUID ownerId, GenerateCoverLetterCommand cmd) {
        enforceCoverLetterLimit(ownerId);
        if (isBlank(cmd.jobDescription()) && isBlank(cmd.targetRole())) {
            throw DomainException.invalid("Job description or target role is required to generate a cover letter.");
        }

        CoverLetterTemplateDefinition tpl = requireValidTemplate(cmd.templateCode());
        ResumeSource resolvedResume = resolveOptionalResume(
            ownerId, cmd.sourceResumeId(), cmd.resumeFileId(), cmd.resumeBytes(), cmd.resumeMimeType(), cmd.resumeFileName()
        );

        ResumeContent resumeContent = resolvedResume != null ? resolvedResume.content() : null;
        String resolvedCompanyName = CoverLetterTextSanitizer.cleanCompanyName(cmd.companyName(), cmd.companyDetails());
        String resolvedCompanyAddress = CoverLetterTextSanitizer.cleanCompanyAddress(cmd.companyAddress(), cmd.companyDetails(), resolvedCompanyName);
        String cleanCompanyDetails = CoverLetterTextSanitizer.cleanCompanyDetails(resolvedCompanyName, resolvedCompanyAddress, cmd.companyDetails());
        String cleanRole = CoverLetterTextSanitizer.cleanRoleTitle(cmd.targetRole(), cmd.jobDescription(), resumeContent);

        CoverLetterContent base = buildInitialContentFromResumeAndAccount(
            ownerId, resumeContent, resolvedCompanyName, resolvedCompanyAddress, cleanCompanyDetails, cmd.recipient()
        );

        UUID letterId = UuidV7.next();
        UUID v1Id = UuidV7.next();
        boolean aiEnhanced = false;
        List<ResumeChangeLogItem> changeLog = new ArrayList<>();

        Optional<CoverLetterAiAssistPort.GeneratedLetterBody> aiResult = aiAssistPort.generateCoverLetterBody(
            ownerId, letterId, base, resumeContent, cleanRole, cmd.jobDescription(),
            resolvedCompanyName, cmd.companyDetails(), cmd.tone()
        );

        String bodyText;
        String salutation = base.salutation();
        String closing = base.closing();
        if (aiResult.isPresent() && !isBlank(aiResult.get().coverBody())) {
            aiEnhanced = true;
            bodyText = CoverLetterTextSanitizer.cleanProseBody(aiResult.get().coverBody(), cmd.companyDetails(), resolvedCompanyName);
            salutation = CoverLetterTextSanitizer.cleanSalutation(aiResult.get().salutation(), base.recipient());
            closing = CoverLetterTextSanitizer.cleanClosing(aiResult.get().closing());
            changeLog.add(new ResumeChangeLogItem(
                "AI_DRAFT",
                "AI-drafted cover letter",
                !isBlank(aiResult.get().changeSummary())
                    ? aiResult.get().changeSummary()
                    : "Drafted tailored 3–4 paragraph cover letter mapped to priority JD requirements.",
                "", ""
            ));
        } else {
            bodyText = generatorEngine.generateBaselineBody(
                base, resumeContent, cleanRole, cmd.jobDescription(), cmd.companyDetails(), cmd.tone()
            );
            changeLog.add(new ResumeChangeLogItem(
                "DRAFT",
                "Tailored cover letter draft",
                resolvedResume != null
                    ? "Drafted concise 250–350 word cover letter mapping JD requirements to verified resume evidence."
                    : "Drafted concise cover letter tailored to your target role and job description.",
                "", ""
            ));
        }

        CoverLetterContent finalContent = base.withLetterText(salutation, bodyText, closing);
        CoverLetterScoreResult score = generatorEngine.scoreCoverLetter(finalContent, cleanRole, cmd.jobDescription());
        String finalTitle = CoverLetterTextSanitizer.sanitizeProvidedTitle(
            cmd.title(), cleanRole, resolvedCompanyName, "Cover Letter"
        );

        CoverLetterEntity entity = new CoverLetterEntity();
        entity.setId(letterId);
        entity.setUserId(ownerId);
        entity.setTitle(truncate(finalTitle, 150));
        entity.setType(resolvedResume != null ? "FROM_RESUME" : "SCRATCH");
        entity.setStatus("DRAFT");
        entity.setTemplateCode(tpl.code());
        entity.setCurrentVersionId(v1Id);
        entity.setCurrentContent(finalContent);
        entity.setSchemaVersion(1);
        entity.setTargetRole(truncateNullable(!cleanRole.isBlank() ? cleanRole : cmd.targetRole(), 150));
        entity.setTargetJobDescription(cmd.jobDescription());
        entity.setTargetJobUrl(truncateNullable(cmd.jobLink(), 500));
        entity.setSourceResumeId(cmd.sourceResumeId());
        entity.setSourceFileId(resolvedResume != null ? resolvedResume.fileId() : null);
        entity.setAtsScore(score.atsScore());
        entity.setLastAnalyzedAt(Instant.now());
        entity.setAiChangeLog(changeLog);
        coverLetterRepo.saveAndFlush(entity);

        versionRepo.save(createVersionEntity(v1Id, letterId, 1, finalContent, "GENERATED", ownerId));
        return new GenerateCoverLetterView(toDetailView(entity, tpl, score, 1), aiEnhanced, changeLog);
    }

    // --- Import & Improve Old Cover Letter ---

    @Transactional
    public CoverLetterDetailView importOldLetter(UUID ownerId, ImportCoverLetterCommand cmd) {
        enforceCoverLetterLimit(ownerId);
        CoverLetterTemplateDefinition tpl = requireValidTemplate(cmd.templateCode());
        ParsedOldLetterSource parsed = resolveOldLetterSource(
            ownerId, cmd.fileId(), cmd.uploadedBytes(), cmd.mimeType(), cmd.fileName(), cmd.rawText()
        );
        CoverLetterContent content = prefillFromAccount(ownerId, parsed.content());
        CoverLetterScoreResult score = generatorEngine.scoreCoverLetter(content, cmd.targetRole(), cmd.jobDescription());

        UUID letterId = UuidV7.next();
        UUID v1Id = UuidV7.next();
        String cleanRole = CoverLetterTextSanitizer.cleanRoleTitle(cmd.targetRole(), cmd.jobDescription(), null);
        String finalTitle = CoverLetterTextSanitizer.sanitizeProvidedTitle(
            cmd.title(), cleanRole, content.resolvedCompanyName(), stripExtension(parsed.fileName())
        );

        CoverLetterEntity entity = new CoverLetterEntity();
        entity.setId(letterId);
        entity.setUserId(ownerId);
        entity.setTitle(truncate(finalTitle, 150));
        entity.setType("IMPORTED");
        entity.setStatus("DRAFT");
        entity.setTemplateCode(tpl.code());
        entity.setCurrentVersionId(v1Id);
        entity.setCurrentContent(content);
        entity.setSchemaVersion(1);
        entity.setTargetRole(truncateNullable(cmd.targetRole(), 150));
        entity.setTargetJobDescription(cmd.jobDescription());
        entity.setTargetJobUrl(truncateNullable(cmd.jobLink(), 500));
        entity.setSourceFileId(parsed.fileId());
        entity.setAtsScore(score.atsScore());
        entity.setLastAnalyzedAt(Instant.now());
        entity.setAiChangeLog(List.of());
        coverLetterRepo.saveAndFlush(entity);

        versionRepo.save(createVersionEntity(v1Id, letterId, 1, content, "IMPORTED", ownerId));
        return toDetailView(entity, tpl, score, 1);
    }

    @Transactional
    public ImproveCoverLetterView improveOldLetter(UUID ownerId, ImproveCoverLetterCommand cmd) {
        enforceCoverLetterLimit(ownerId);
        CoverLetterTemplateDefinition tpl = requireValidTemplate(cmd.templateCode());
        ParsedOldLetterSource oldSource = resolveOldLetterSource(
            ownerId, cmd.oldLetterFileId(), cmd.oldLetterBytes(), cmd.oldLetterMimeType(), cmd.oldLetterFileName(), cmd.oldLetterText()
        );
        ResumeSource optionalResume = resolveOptionalResume(
            ownerId, cmd.sourceResumeId(), cmd.resumeFileId(), cmd.resumeBytes(), cmd.resumeMimeType(), cmd.resumeFileName()
        );

        CoverLetterContent oldContent = prefillFromAccount(ownerId, oldSource.content());
        ResumeContent resumeContent = optionalResume != null ? optionalResume.content() : null;
        String rawCompanyContext = !isBlank(cmd.companyDetails()) ? cmd.companyDetails() : oldContent.companyDetails();
        String resolvedCompanyName = CoverLetterTextSanitizer.cleanCompanyName(
            !isBlank(cmd.companyName()) ? cmd.companyName() : oldContent.companyName(),
            rawCompanyContext
        );
        String resolvedCompanyAddress = CoverLetterTextSanitizer.cleanCompanyAddress(
            !isBlank(cmd.companyAddress()) ? cmd.companyAddress() : oldContent.companyAddress(),
            rawCompanyContext,
            resolvedCompanyName
        );
        String cleanCompanyDetails = CoverLetterTextSanitizer.cleanCompanyDetails(
            resolvedCompanyName, resolvedCompanyAddress, rawCompanyContext
        );
        String cleanRole = CoverLetterTextSanitizer.cleanRoleTitle(cmd.targetRole(), cmd.jobDescription(), resumeContent);

        CoverLetterContent oldWithCompany = oldContent.withCompany(resolvedCompanyName, resolvedCompanyAddress, cleanCompanyDetails);
        ImproveOutcome baselineOutcome = generatorEngine.improveOldLetter(
            oldWithCompany, resumeContent, cleanRole, cmd.jobDescription(), rawCompanyContext, cmd.tone()
        );

        UUID letterId = UuidV7.next();
        UUID v1Id = UuidV7.next();
        CoverLetterContent finalContent = baselineOutcome.improvedContent();
        List<ResumeChangeLogItem> changeLog = new ArrayList<>(baselineOutcome.changeLog());
        boolean aiEnhanced = false;

        Optional<CoverLetterAiAssistPort.GeneratedLetterBody> aiPatch = aiAssistPort.improveOldCoverLetter(
            ownerId, letterId, oldWithCompany, resumeContent, cleanRole, cmd.jobDescription(),
            resolvedCompanyName, rawCompanyContext, cmd.tone()
        );
        if (aiPatch.isPresent() && !isBlank(aiPatch.get().coverBody())) {
            aiEnhanced = true;
            CoverLetterAiAssistPort.GeneratedLetterBody patch = aiPatch.get();
            String cleanedAiBody = CoverLetterTextSanitizer.cleanProseBody(patch.coverBody(), rawCompanyContext, resolvedCompanyName);
            finalContent = finalContent.withLetterText(
                CoverLetterTextSanitizer.cleanSalutation(patch.salutation(), finalContent.recipient()),
                cleanedAiBody,
                CoverLetterTextSanitizer.cleanClosing(patch.closing())
            );
            if (!isBlank(patch.changeSummary())) {
                changeLog.add(0, new ResumeChangeLogItem("AI_REWRITE", "AI rewrite", patch.changeSummary(), "", ""));
            }
        }

        CoverLetterScoreResult afterScore = generatorEngine.scoreCoverLetter(finalContent, cleanRole, cmd.jobDescription());
        String finalTitle = CoverLetterTextSanitizer.sanitizeProvidedTitle(
            cmd.title(), cleanRole, resolvedCompanyName, "Improved Cover Letter"
        );

        CoverLetterEntity entity = new CoverLetterEntity();
        entity.setId(letterId);
        entity.setUserId(ownerId);
        entity.setTitle(truncate(finalTitle, 150));
        entity.setType("IMPROVED");
        entity.setStatus("DRAFT");
        entity.setTemplateCode(tpl.code());
        entity.setCurrentVersionId(v1Id);
        entity.setCurrentContent(finalContent);
        entity.setSchemaVersion(1);
        entity.setTargetRole(truncateNullable(!cleanRole.isBlank() ? cleanRole : cmd.targetRole(), 150));
        entity.setTargetJobDescription(cmd.jobDescription());
        entity.setTargetJobUrl(truncateNullable(cmd.jobLink(), 500));
        entity.setSourceResumeId(cmd.sourceResumeId());
        entity.setSourceFileId(oldSource.fileId());
        entity.setAtsScore(afterScore.atsScore());
        entity.setLastAnalyzedAt(Instant.now());
        entity.setAiChangeLog(changeLog);
        coverLetterRepo.saveAndFlush(entity);

        versionRepo.save(createVersionEntity(v1Id, letterId, 1, finalContent, "IMPROVED", ownerId));
        return new ImproveCoverLetterView(
            toDetailView(entity, tpl, afterScore, 1),
            baselineOutcome.scoreBefore(),
            afterScore.atsScore(),
            aiEnhanced,
            changeLog
        );
    }

    // --- Live Editor Assistants & Scoring ---

    public GenerateBodyResult generateBodyAssist(UUID ownerId, GenerateBodyCommand cmd) {
        CoverLetterContent current = cmd.content() != null ? cmd.content().normalized() : CoverLetterContent.empty();
        String rawCompanyContext = !isBlank(cmd.companyDetails()) ? cmd.companyDetails() : current.companyDetails();
        String resolvedCompanyName = CoverLetterTextSanitizer.cleanCompanyName(
            !isBlank(cmd.companyName()) ? cmd.companyName() : current.companyName(),
            rawCompanyContext
        );
        ResumeSource optionalResume = resolveOptionalResume(
            ownerId, cmd.sourceResumeId(), null, null, null, null
        );
        ResumeContent resumeContent = optionalResume != null ? optionalResume.content() : null;
        String cleanRole = CoverLetterTextSanitizer.cleanRoleTitle(cmd.targetRole(), cmd.jobDescription(), resumeContent);

        Optional<CoverLetterAiAssistPort.GeneratedLetterBody> aiResult = aiAssistPort.generateCoverLetterBody(
            ownerId, cmd.coverLetterId(), current, resumeContent,
            cleanRole, cmd.jobDescription(), resolvedCompanyName, rawCompanyContext, cmd.tone()
        );
        if (aiResult.isPresent() && !isBlank(aiResult.get().coverBody())) {
            String cleanedBody = CoverLetterTextSanitizer.cleanProseBody(aiResult.get().coverBody(), rawCompanyContext, resolvedCompanyName);
            return new GenerateBodyResult(
                CoverLetterTextSanitizer.cleanSalutation(aiResult.get().salutation(), current.recipient()),
                cleanedBody,
                CoverLetterTextSanitizer.cleanClosing(aiResult.get().closing()),
                true
            );
        }

        CoverLetterContent base = current.withCompany(resolvedCompanyName, current.companyAddress(), current.companyDetails());
        String baseline = generatorEngine.generateBaselineBody(
            base, resumeContent, cleanRole, cmd.jobDescription(), rawCompanyContext, cmd.tone()
        );
        return new GenerateBodyResult(current.salutation(), baseline, current.closing(), false);
    }

    public CoverLetterScoreResult previewScore(CoverLetterContent rawContent, String targetRole, String jobDescription) {
        return generatorEngine.scoreCoverLetter(rawContent, targetRole, jobDescription);
    }

    // --- PDF & DOCX Export ---

    @Transactional
    public ExportedFileView exportCoverLetter(UUID ownerId, UUID coverLetterId, String rawFormat, String overrideTemplateCode) {
        CoverLetterEntity entity = requireOwned(ownerId, coverLetterId);
        String format = normalizeFormat(rawFormat);
        String templateCode = !isBlank(overrideTemplateCode)
            ? requireValidTemplate(overrideTemplateCode).code()
            : entity.getTemplateCode();

        Optional<CoverLetterExportEntity> existing = exportRepo.findByVersionIdAndTemplateCodeAndFormat(
            entity.getCurrentVersionId(), templateCode, format
        );
        if (existing.isPresent() && existing.get().getContentBytes() != null && existing.get().getContentBytes().length > 0) {
            return toExportedFileView(existing.get());
        }

        CoverLetterTemplateDefinition tpl = CoverLetterTemplateCatalog.resolveOrDefault(templateCode);
        CoverLetterContent content = entity.getCurrentContent() != null
            ? entity.getCurrentContent().normalized()
            : CoverLetterContent.empty();

        byte[] bytes = "DOCX".equals(format)
            ? docxRenderer.render(content, tpl)
            : pdfRenderer.render(content, tpl);
        String mimeType = "DOCX".equals(format) ? MIME_DOCX : MIME_PDF;
        String fileName = buildExportFileName(content, tpl, format);

        CoverLetterExportEntity exp = existing.orElseGet(CoverLetterExportEntity::new);
        if (exp.getId() == null) {
            exp.setId(UuidV7.next());
            exp.setFileId(UuidV7.next());
        }
        exp.setOwnerId(ownerId);
        exp.setCoverLetterId(coverLetterId);
        exp.setVersionId(entity.getCurrentVersionId());
        exp.setTemplateCode(tpl.code());
        exp.setFormat(format);
        exp.setStatus("READY");
        exp.setFileName(fileName);
        exp.setMimeType(mimeType);
        exp.setFileSize(bytes.length);
        exp.setSha256(sha256Hex(bytes));
        exp.setContentBytes(bytes);
        exportRepo.save(exp);

        return toExportedFileView(exp);
    }

    @Transactional(readOnly = true)
    public ExportedFilePayload downloadExport(UUID ownerId, UUID coverLetterId, UUID exportId) {
        requireOwned(ownerId, coverLetterId);
        CoverLetterExportEntity exp = exportRepo.findByIdAndOwnerId(exportId, ownerId)
            .orElseThrow(() -> DomainException.missing("Cover letter export"));
        if (!exp.getCoverLetterId().equals(coverLetterId) || exp.getContentBytes() == null) {
            throw DomainException.missing("Cover letter export file");
        }
        return new ExportedFilePayload(exp.getFileName(), exp.getMimeType(), exp.getContentBytes());
    }

    // --- DataParticipant ---

    @Override
    public String module() {
        return "cover-letter-builder";
    }

    @Override
    @Transactional(readOnly = true)
    public Object exportData(UUID owner) {
        return listCoverLetters(owner);
    }

    @Override
    @Transactional
    public void eraseData(UUID owner) {
        List<CoverLetterEntity> letters = coverLetterRepo.findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(owner);
        Instant now = Instant.now();
        for (CoverLetterEntity l : letters) {
            l.setDeletedAt(now);
            coverLetterRepo.save(l);
        }
    }

    // --- Helpers ---

    private void enforceCoverLetterLimit(UUID ownerId) {
        long count = coverLetterRepo.countByUserIdAndDeletedAtIsNull(ownerId);
        if (count >= MAX_COVER_LETTERS_PER_USER) {
            throw new DomainException(ErrorCode.PLAN_LIMIT_REACHED, MAX_COVER_LETTERS_MESSAGE);
        }
    }

    private CoverLetterEntity requireOwned(UUID ownerId, UUID id) {
        return coverLetterRepo.findByIdAndUserIdAndDeletedAtIsNull(id, ownerId)
            .orElseThrow(() -> DomainException.missing("Cover letter"));
    }

    private CoverLetterTemplateDefinition requireValidTemplate(String code) {
        if (isBlank(code)) {
            return CoverLetterTemplateCatalog.resolveOrDefault(CoverLetterTemplateCatalog.DEFAULT_TEMPLATE_CODE);
        }
        return CoverLetterTemplateCatalog.find(code)
            .orElseThrow(() -> DomainException.invalid("Unknown cover letter template code: " + code));
    }

    private CoverLetterContent prefillFromAccount(UUID ownerId, CoverLetterContent content) {
        CoverLetterContent c = content != null ? content.normalized() : CoverLetterContent.empty();
        String name = c.fullName();
        String email = c.email();
        String location = c.location();

        if (name.isBlank() || location.isBlank()) {
            try {
                AccountApi.Profile profile = accountApi.profile(ownerId);
                if (name.isBlank() && profile.fullName() != null) name = profile.fullName().strip();
                if (location.isBlank() && profile.country() != null) location = profile.country().strip();
            } catch (Exception ignored) {
            }
        }
        if (email.isBlank()) {
            try {
                IdentityApi.UserSummary user = identityApi.user(ownerId);
                if (user.email() != null) email = user.email().strip();
            } catch (Exception ignored) {
            }
        }

        return new CoverLetterContent(
            name, email, c.phone(), location, c.linkedinUrl(),
            c.date(), c.recipient(), c.companyDetails(), c.salutation(), c.coverBody(), c.closing(),
            c.companyName(), c.companyAddress()
        ).normalized();
    }

    private CoverLetterContent buildInitialContentFromResumeAndAccount(
            UUID ownerId,
            ResumeContent resume,
            String companyName,
            String companyAddress,
            String cleanCompanyDetails,
            String recipient) {
        String name = resume != null && resume.contact() != null ? resume.contact().fullName() : "";
        String email = resume != null && resume.contact() != null ? resume.contact().email() : "";
        String phone = resume != null && resume.contact() != null ? resume.contact().phone() : "";
        String location = resume != null && resume.contact() != null
            ? String.join(", ", java.util.stream.Stream.of(resume.contact().city(), resume.contact().state(), resume.contact().country())
                .filter(s -> s != null && !s.isBlank()).toList())
            : "";
        String linkedin = resume != null && resume.contact() != null ? resume.contact().linkedinUrl() : "";

        CoverLetterContent base = new CoverLetterContent(
            name, email, phone, location, linkedin,
            "", recipient, cleanCompanyDetails, "", "", "",
            companyName, companyAddress
        ).normalized();
        return prefillFromAccount(ownerId, base);
    }

    private ResumeSource resolveOptionalResume(
            UUID ownerId,
            UUID sourceResumeId,
            UUID resumeFileId,
            byte[] uploadedBytes,
            String mimeType,
            String fileName) {
        if (sourceResumeId != null) {
            ResumeEntity r = resumeRepo.findByIdAndUserIdAndDeletedAtIsNull(sourceResumeId, ownerId)
                .orElseThrow(() -> DomainException.missing("Source resume"));
            return new ResumeSource(r.getSourceFileId(), r.getCurrentContent());
        }
        if (resumeFileId != null) {
            UploadedFileData file = analysisApi.uploadedFile(ownerId, resumeFileId)
                .orElseThrow(() -> DomainException.missing("Uploaded resume file"));
            ParsedDocument parsed = parser.parse(file.contentBytes(), file.mimeType());
            return new ResumeSource(file.fileId(), resumeMapper.fromParsedDocument(parsed, null));
        }
        if (uploadedBytes != null && uploadedBytes.length > 0) {
            String safeName = isBlank(fileName) ? "resume.pdf" : fileName.strip();
            String safeMime = !isBlank(mimeType) ? mimeType : inferMimeType(safeName);
            UploadedFileData stored = analysisApi.storeUploadedFile(ownerId, uploadedBytes, safeMime, safeName);
            ParsedDocument parsed = parser.parse(uploadedBytes, safeMime);
            return new ResumeSource(stored.fileId(), resumeMapper.fromParsedDocument(parsed, null));
        }
        return null;
    }

    private ParsedOldLetterSource resolveOldLetterSource(
            UUID ownerId,
            UUID fileId,
            byte[] uploadedBytes,
            String mimeType,
            String fileName,
            String rawText) {
        if (fileId != null) {
            UploadedFileData file = analysisApi.uploadedFile(ownerId, fileId)
                .orElseThrow(() -> DomainException.missing("Uploaded cover letter file"));
            ParsedDocument parsed = parser.parse(file.contentBytes(), file.mimeType());
            return new ParsedOldLetterSource(file.fileId(), file.fileName(), coverLetterMapper.fromParsedDocument(parsed));
        }
        if (uploadedBytes != null && uploadedBytes.length > 0) {
            String safeName = isBlank(fileName) ? "cover-letter.pdf" : fileName.strip();
            String safeMime = !isBlank(mimeType) ? mimeType : inferMimeType(safeName);
            UploadedFileData stored = analysisApi.storeUploadedFile(ownerId, uploadedBytes, safeMime, safeName);
            ParsedDocument parsed = parser.parse(uploadedBytes, safeMime);
            return new ParsedOldLetterSource(stored.fileId(), safeName, coverLetterMapper.fromParsedDocument(parsed));
        }
        if (!isBlank(rawText)) {
            return new ParsedOldLetterSource(null, "pasted-cover-letter.txt", coverLetterMapper.fromRawText(rawText));
        }
        throw DomainException.invalid("Upload an old cover letter file, provide fileId, or paste cover letter text.");
    }

    private CoverLetterVersionEntity createVersionEntity(
            UUID id, UUID coverLetterId, int number, CoverLetterContent content, String reason, UUID createdBy) {
        CoverLetterVersionEntity v = new CoverLetterVersionEntity();
        v.setId(id);
        v.setCoverLetterId(coverLetterId);
        v.setNumber(number);
        v.setContent(content);
        v.setSchemaVersion(1);
        v.setReason(reason);
        v.setCreatedBy(createdBy);
        v.setCreatedAt(Instant.now());
        return v;
    }

    private TemplateView toTemplateView(CoverLetterTemplateDefinition def, Map<String, Object> dbPreviewConfig) {
        var s = def.style();
        Map<String, Object> layoutConfig = new LinkedHashMap<>();
        if (dbPreviewConfig != null && !dbPreviewConfig.isEmpty()) {
            layoutConfig.putAll(dbPreviewConfig);
        }
        layoutConfig.put("layoutStyle", s.layoutStyle());
        layoutConfig.put("fontFamily", s.fontFamily());
        layoutConfig.put("headingFontFamily", s.headingFontFamily());
        layoutConfig.put("accentColor", s.accentColor());
        layoutConfig.put("secondaryColor", s.secondaryColor());
        layoutConfig.put("textColor", s.textColor());
        layoutConfig.put("mutedColor", s.mutedColor());
        layoutConfig.put("headerAlignment", s.headerAlignment().name());
        layoutConfig.put("dividerStyle", s.dividerStyle().name());
        layoutConfig.put("density", s.density().name());
        layoutConfig.put("nameFontSizePt", s.nameFontSizePt());
        layoutConfig.put("contactFontSizePt", CoverLetterTemplateCatalog.STANDARD_CONTACT_FONT_SIZE_PT);
        layoutConfig.put("bodyFontSizePt", s.bodyFontSizePt());
        layoutConfig.put("lineSpacing", CoverLetterTemplateCatalog.STANDARD_LINE_SPACING);
        layoutConfig.put("paragraphSpacingPt", CoverLetterTemplateCatalog.STANDARD_PARAGRAPH_SPACING_PT);
        layoutConfig.put("marginPt", CoverLetterTemplateCatalog.STANDARD_MARGIN_PT);
        layoutConfig.put("pageSize", CoverLetterTemplateCatalog.STANDARD_PAGE_SIZE);
        layoutConfig.put("textAlign", "LEFT");
        layoutConfig.put("maxPages", CoverLetterTemplateCatalog.MAX_PAGES);
        layoutConfig.put("targetMinWords", CoverLetterTemplateCatalog.TARGET_MIN_WORDS);
        layoutConfig.put("targetMaxWords", CoverLetterTemplateCatalog.TARGET_MAX_WORDS);

        return new TemplateView(
            def.code(),
            def.name(),
            def.badge(),
            def.tagline(),
            def.description(),
            def.category(),
            def.supportsAts(),
            def.premiumOnly(),
            "/api/v1/cover-letter-templates/" + def.code() + "/preview.svg",
            layoutConfig
        );
    }

    private CoverLetterSummaryView toSummaryView(CoverLetterEntity e) {
        return new CoverLetterSummaryView(
            e.getId(),
            e.getTitle(),
            e.getType(),
            e.getStatus(),
            e.getTemplateCode(),
            e.getTargetRole(),
            e.getAtsScore(),
            e.updatedAt
        );
    }

    private CoverLetterDetailView toDetailView(
            CoverLetterEntity e,
            CoverLetterTemplateDefinition tpl,
            CoverLetterScoreResult score,
            int versionNumber) {
        return new CoverLetterDetailView(
            e.getId(),
            e.getTitle(),
            e.getType(),
            e.getStatus(),
            e.getTemplateCode(),
            toTemplateView(tpl, null),
            versionNumber,
            e.getTargetRole(),
            e.getTargetJobDescription(),
            e.getTargetJobUrl(),
            e.getCurrentContent(),
            score,
            e.getAiChangeLog(),
            e.updatedAt
        );
    }

    private ExportedFileView toExportedFileView(CoverLetterExportEntity exp) {
        return new ExportedFileView(
            exp.getId(),
            exp.getCoverLetterId(),
            exp.getVersionId(),
            exp.getTemplateCode(),
            exp.getFormat(),
            exp.getFileName(),
            exp.getMimeType(),
            exp.getFileSize(),
            "/api/v1/cover-letters/" + exp.getCoverLetterId() + "/exports/" + exp.getId() + "/download"
        );
    }

    private static String normalizeFormat(String rawFormat) {
        if (isBlank(rawFormat)) return "PDF";
        String f = rawFormat.strip().toUpperCase(Locale.ROOT);
        if (!"PDF".equals(f) && !"DOCX".equals(f)) {
            throw DomainException.invalid("Unsupported export format: " + rawFormat + ". Allowed: PDF, DOCX");
        }
        return f;
    }

    private static String inferMimeType(String fileName) {
        String lower = fileName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".docx")) return MIME_DOCX;
        if (lower.endsWith(".txt")) return "text/plain";
        if (lower.endsWith(".png")) return "image/png";
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) return "image/jpeg";
        return MIME_PDF;
    }

    private static String buildExportFileName(CoverLetterContent c, CoverLetterTemplateDefinition tpl, String format) {
        String rawBase = (!c.fullName().isBlank() ? c.fullName() : "Cover_Letter")
            + "_" + tpl.name() + "_Cover_Letter";
        String safeBase = rawBase.replaceAll("[^A-Za-z0-9]+", "_").replaceAll("^_+|_+$", "");
        return safeBase + ("DOCX".equals(format) ? ".docx" : ".pdf");
    }

    private static String stripExtension(String fileName) {
        if (fileName == null || fileName.isBlank()) return "Imported Cover Letter";
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder sb = new StringBuilder(hash.length * 2);
            for (byte b : hash) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String truncateNullable(String s, int max) {
        return s == null ? null : (s.length() <= max ? s.strip() : s.strip().substring(0, max));
    }

    // --- Service Commands & Views ---

    private record ResumeSource(UUID fileId, ResumeContent content) {}
    private record ParsedOldLetterSource(UUID fileId, String fileName, CoverLetterContent content) {}

    public record CreateCoverLetterCommand(
        String title,
        String templateCode,
        String targetRole,
        String jobDescription,
        String jobLink,
        String companyDetails,
        Boolean prefillFromAccount,
        CoverLetterContent content,
        String companyName,
        String companyAddress
    ) {}

    public record UpdateCoverLetterCommand(
        String title,
        String templateCode,
        String status,
        String targetRole,
        String targetJobDescription,
        String targetJobUrl,
        CoverLetterContent content,
        Boolean createVersionSnapshot,
        String versionReason,
        String companyName,
        String companyAddress,
        String companyDetails
    ) {}

    public record GenerateCoverLetterCommand(
        String title,
        String templateCode,
        String targetRole,
        String jobDescription,
        String jobLink,
        String companyDetails,
        String companyName,
        String companyAddress,
        String recipient,
        String tone,
        UUID sourceResumeId,
        UUID resumeFileId,
        byte[] resumeBytes,
        String resumeMimeType,
        String resumeFileName
    ) {}

    public record ImportCoverLetterCommand(
        String title,
        String templateCode,
        String targetRole,
        String jobDescription,
        String jobLink,
        UUID fileId,
        byte[] uploadedBytes,
        String mimeType,
        String fileName,
        String rawText
    ) {}

    public record ImproveCoverLetterCommand(
        String title,
        String templateCode,
        String targetRole,
        String jobDescription,
        String jobLink,
        String companyDetails,
        String companyName,
        String companyAddress,
        String tone,
        UUID oldLetterFileId,
        byte[] oldLetterBytes,
        String oldLetterMimeType,
        String oldLetterFileName,
        String oldLetterText,
        UUID sourceResumeId,
        UUID resumeFileId,
        byte[] resumeBytes,
        String resumeMimeType,
        String resumeFileName
    ) {}

    public record GenerateBodyCommand(
        UUID coverLetterId,
        CoverLetterContent content,
        String targetRole,
        String jobDescription,
        String companyName,
        String companyDetails,
        String tone,
        UUID sourceResumeId
    ) {}

    public record GenerateBodyResult(
        String salutation,
        String coverBody,
        String closing,
        boolean aiEnhanced
    ) {}

    public record TemplateView(
        String code,
        String name,
        String badge,
        String tagline,
        String description,
        String category,
        boolean supportsAts,
        boolean premiumOnly,
        String previewSvgUrl,
        Map<String, Object> layoutConfig
    ) {}

    public record CoverLetterSummaryView(
        UUID id,
        String title,
        String type,
        String status,
        String templateCode,
        String targetRole,
        Integer atsScore,
        Instant updatedAt
    ) {}

    public record CoverLetterDetailView(
        UUID id,
        String title,
        String type,
        String status,
        String templateCode,
        TemplateView template,
        int versionNumber,
        String targetRole,
        String targetJobDescription,
        String targetJobUrl,
        CoverLetterContent content,
        CoverLetterScoreResult score,
        List<ResumeChangeLogItem> changeLog,
        Instant updatedAt
    ) {}

    public record GenerateCoverLetterView(
        CoverLetterDetailView coverLetter,
        boolean aiEnhanced,
        List<ResumeChangeLogItem> changeLog
    ) {}

    public record ImproveCoverLetterView(
        CoverLetterDetailView coverLetter,
        int scoreBefore,
        int scoreAfter,
        boolean aiEnhanced,
        List<ResumeChangeLogItem> changeLog
    ) {}

    public record ExportedFileView(
        UUID exportId,
        UUID coverLetterId,
        UUID versionId,
        String templateCode,
        String format,
        String fileName,
        String mimeType,
        long fileSize,
        String downloadUrl
    ) {}

    public record ExportedFilePayload(
        String fileName,
        String mimeType,
        byte[] bytes
    ) {}
}
