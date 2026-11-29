package com.opticareer.app.modules.resume.application;

import com.opticareer.app.modules.account.AccountApi;
import com.opticareer.app.modules.analysis.AnalysisApi;
import com.opticareer.app.modules.analysis.AnalysisApi.UploadedFileData;
import com.opticareer.app.modules.analysis.domain.AnalysisResult;
import com.opticareer.app.modules.analysis.domain.ParsedDocument;
import com.opticareer.app.modules.analysis.parsing.DocumentParserService;
import com.opticareer.app.modules.analysis.scoring.ResumeScoreEngine;
import com.opticareer.app.modules.identity.IdentityApi;
import com.opticareer.app.modules.resume.domain.ResumeBuilderAssistantEngine;
import com.opticareer.app.modules.resume.domain.ResumeBuilderAssistantEngine.*;
import com.opticareer.app.modules.resume.domain.ResumeChangeLogItem;
import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.modules.resume.domain.ResumeContent.*;
import com.opticareer.app.modules.resume.domain.ResumeContentDocumentMapper;
import com.opticareer.app.modules.resume.domain.ResumeTailoringEngine;
import com.opticareer.app.modules.resume.domain.ResumeTailoringEngine.TailoringOutcome;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.TemplateDefinition;
import com.opticareer.app.modules.resume.infrastructure.persistence.*;
import com.opticareer.app.modules.resume.rendering.DocxResumeRenderer;
import com.opticareer.app.modules.resume.rendering.ExportFormattingHelper;
import com.opticareer.app.modules.resume.rendering.PdfResumeRenderer;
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
 * Core orchestration service for OptiCareer's Resume Builder:
 * template discovery, 8-step guided authoring with immutable versioning, live ATS scoring,
 * Quick Tailor (upload/existing -> JD-aligned draft), AI/algorithmic step assistants, and PDF/DOCX exports.
 */
@Service
public class ResumeBuilderService implements DataParticipant {

    private static final String MIME_PDF = "application/pdf";
    private static final String MIME_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    private final ResumeTemplateJpaRepository templateRepo;
    private final ResumeJpaRepository resumeRepo;
    private final ResumeVersionJpaRepository versionRepo;
    private final ResumeExportJpaRepository exportRepo;
    private final AnalysisApi analysisApi;
    private final AccountApi accountApi;
    private final IdentityApi identityApi;
    private final DocumentParserService parser;
    private final ResumeScoreEngine scoreEngine;
    private final ResumeContentDocumentMapper contentMapper;
    private final ResumeTailoringEngine tailoringEngine;
    private final ResumeBuilderAssistantEngine assistantEngine;
    private final ResumeAiAssistPort aiAssistPort;
    private final PdfResumeRenderer pdfRenderer;
    private final DocxResumeRenderer docxRenderer;
    private final Json json;

    public ResumeBuilderService(
            ResumeTemplateJpaRepository templateRepo,
            ResumeJpaRepository resumeRepo,
            ResumeVersionJpaRepository versionRepo,
            ResumeExportJpaRepository exportRepo,
            AnalysisApi analysisApi,
            AccountApi accountApi,
            IdentityApi identityApi,
            DocumentParserService parser,
            ResumeScoreEngine scoreEngine,
            ResumeContentDocumentMapper contentMapper,
            ResumeTailoringEngine tailoringEngine,
            ResumeBuilderAssistantEngine assistantEngine,
            ResumeAiAssistPort aiAssistPort,
            PdfResumeRenderer pdfRenderer,
            DocxResumeRenderer docxRenderer,
            Json json) {
        this.templateRepo = templateRepo;
        this.resumeRepo = resumeRepo;
        this.versionRepo = versionRepo;
        this.exportRepo = exportRepo;
        this.analysisApi = analysisApi;
        this.accountApi = accountApi;
        this.identityApi = identityApi;
        this.parser = parser;
        this.scoreEngine = scoreEngine;
        this.contentMapper = contentMapper;
        this.tailoringEngine = tailoringEngine;
        this.assistantEngine = assistantEngine;
        this.aiAssistPort = aiAssistPort;
        this.pdfRenderer = pdfRenderer;
        this.docxRenderer = docxRenderer;
        this.json = json;
    }

    // --- Template Operations ---

    @Transactional(readOnly = true)
    public List<TemplateView> listTemplates() {
        List<ResumeTemplateEntity> dbRows = templateRepo.findByActiveTrueOrderBySortOrderAscNameAsc();
        if (dbRows.isEmpty()) {
            return ResumeTemplateCatalog.TEMPLATES.stream()
                .map(t -> toTemplateView(t, null))
                .toList();
        }
        return dbRows.stream()
            .map(row -> {
                TemplateDefinition catalogDef = ResumeTemplateCatalog.resolveOrDefault(row.getCode());
                TemplateDefinition merged = new TemplateDefinition(
                    row.getCode(),
                    row.getName(),
                    row.getBadge(),
                    row.getTagline().isBlank() ? catalogDef.tagline() : row.getTagline(),
                    row.getDescription().isBlank() ? catalogDef.description() : row.getDescription(),
                    row.getCategory(),
                    row.isSupportsAts(),
                    row.isPremiumOnly(),
                    row.getSortOrder(),
                    catalogDef.style()
                );
                return toTemplateView(merged, row.getPreviewConfig());
            })
            .toList();
    }

    @Transactional(readOnly = true)
    public TemplateView getTemplate(String code) {
        TemplateDefinition def = requireValidTemplate(code);
        return templateRepo.findById(def.code())
            .map(row -> toTemplateView(def, row.getPreviewConfig()))
            .orElseGet(() -> toTemplateView(def, null));
    }

    public String renderTemplatePreviewSvg(String code) {
        TemplateDefinition def = requireValidTemplate(code);
        return ResumeTemplateCatalog.renderPreviewSvg(def);
    }

    // --- Resume CRUD & Versioning ---

    @Transactional
    public ResumeDetailView createResume(UUID ownerId, CreateResumeCommand cmd) {
        TemplateDefinition template = requireValidTemplate(cmd.templateCode());
        ResumeContent normalized = cmd.content() != null ? cmd.content().normalized() : ResumeContent.empty();
        if (cmd.prefillFromAccount()) {
            normalized = prefillAccountContact(ownerId, normalized);
        }

        String targetRole = firstNonBlank(cmd.targetRole(), normalized.careerTarget().targetRole(), normalized.contact().targetRoleTitle());
        AnalysisResult evaluation = evaluateContent(normalized, targetRole, null);

        UUID resumeId = UuidV7.next();
        UUID versionId = UuidV7.next();
        String title = (cmd.title() != null && !cmd.title().isBlank())
            ? cmd.title().strip()
            : deriveTitle(normalized, "Untitled Resume");

        ResumeEntity entity = new ResumeEntity();
        entity.setId(resumeId);
        entity.setUserId(ownerId);
        entity.setTitle(truncate(title, 150));
        entity.setType("SCRATCH");
        entity.setStatus("DRAFT");
        entity.setTemplateCode(template.code());
        entity.setCurrentVersionId(versionId);
        entity.setCurrentContent(normalized);
        entity.setSchemaVersion(1);
        entity.setTargetRole(truncateNullable(targetRole, 150));
        entity.setAtsScore(evaluation.overallScore());
        entity.setLastAnalyzedAt(Instant.now());
        entity.setAiChangeLog(List.of());
        resumeRepo.saveAndFlush(entity);

        ResumeVersionEntity v1 = createVersionEntity(versionId, resumeId, 1, normalized, "INITIAL", ownerId);
        versionRepo.save(v1);

        return toDetailView(entity, template, evaluation, 1);
    }

    @Transactional(readOnly = true)
    public List<ResumeSummaryView> listResumes(UUID ownerId) {
        return resumeRepo.findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(ownerId).stream()
            .map(e -> {
                TemplateDefinition t = ResumeTemplateCatalog.resolveOrDefault(e.getTemplateCode());
                return new ResumeSummaryView(
                    e.getId(),
                    e.getTitle(),
                    e.getType(),
                    e.getStatus(),
                    e.getTemplateCode(),
                    t.name(),
                    e.getTargetRole(),
                    e.getAtsScore(),
                    e.getCurrentVersionId(),
                    e.updatedAt,
                    e.createdAt
                );
            })
            .toList();
    }

    @Transactional(readOnly = true)
    public ResumeDetailView getResume(UUID ownerId, UUID resumeId) {
        ResumeEntity entity = requireOwnedResume(ownerId, resumeId);
        TemplateDefinition template = ResumeTemplateCatalog.resolveOrDefault(entity.getTemplateCode());
        ResumeContent content = entity.getCurrentContent() != null ? entity.getCurrentContent().normalized() : ResumeContent.empty();
        AnalysisResult evaluation = evaluateContent(content, entity.getTargetRole(), entity.getTargetJobDescription());
        int versionCount = versionRepo.findByResumeIdOrderByNumberDesc(resumeId).size();
        return toDetailView(entity, template, evaluation, Math.max(1, versionCount));
    }

    @Transactional
    public ResumeDetailView updateResume(UUID ownerId, UUID resumeId, UpdateResumeCommand cmd) {
        ResumeEntity entity = requireOwnedResume(ownerId, resumeId);
        if (cmd.templateCode() != null && !cmd.templateCode().isBlank()) {
            TemplateDefinition tpl = requireValidTemplate(cmd.templateCode());
            entity.setTemplateCode(tpl.code());
        }
        if (cmd.title() != null && !cmd.title().isBlank()) {
            entity.setTitle(truncate(cmd.title().strip(), 150));
        }
        if (cmd.status() != null && !cmd.status().isBlank()) {
            String upperStatus = cmd.status().strip().toUpperCase(Locale.ROOT);
            if (!Set.of("DRAFT", "READY", "ARCHIVED").contains(upperStatus)) {
                throw DomainException.invalid("Invalid resume status. Allowed: DRAFT, READY, ARCHIVED.");
            }
            entity.setStatus(upperStatus);
        }
        if (cmd.targetRole() != null) {
            entity.setTargetRole(truncateNullable(cmd.targetRole().strip(), 150));
        }
        if (cmd.targetJobDescription() != null) {
            entity.setTargetJobDescription(cmd.targetJobDescription().strip());
        }
        if (cmd.targetJobUrl() != null) {
            entity.setTargetJobUrl(truncateNullable(cmd.targetJobUrl().strip(), 500));
        }

        ResumeContent nextContent = cmd.content() != null
            ? cmd.content().normalized()
            : (entity.getCurrentContent() != null ? entity.getCurrentContent().normalized() : ResumeContent.empty());

        boolean contentChanged = !json.canonical(nextContent).equals(json.canonical(
            entity.getCurrentContent() != null ? entity.getCurrentContent().normalized() : ResumeContent.empty()
        ));

        if (contentChanged || cmd.createVersionSnapshot()) {
            int nextNum = versionRepo.findFirstByResumeIdOrderByNumberDesc(resumeId)
                .map(v -> v.getNumber() + 1)
                .orElse(1);
            UUID nextVersionId = UuidV7.next();
            String reason = (cmd.versionReason() != null && !cmd.versionReason().isBlank())
                ? truncate(cmd.versionReason().strip().toUpperCase(Locale.ROOT), 20)
                : "SAVE";
            versionRepo.save(createVersionEntity(nextVersionId, resumeId, nextNum, nextContent, reason, ownerId));
            entity.setCurrentVersionId(nextVersionId);
            entity.setCurrentContent(nextContent);
        }

        String effectiveTargetRole = firstNonBlank(entity.getTargetRole(), nextContent.careerTarget().targetRole(), nextContent.contact().targetRoleTitle());
        entity.setTargetRole(truncateNullable(effectiveTargetRole, 150));

        AnalysisResult evaluation = evaluateContent(nextContent, entity.getTargetRole(), entity.getTargetJobDescription());
        entity.setAtsScore(evaluation.overallScore());
        entity.setLastAnalyzedAt(Instant.now());
        resumeRepo.save(entity);

        int versionCount = versionRepo.findByResumeIdOrderByNumberDesc(resumeId).size();
        TemplateDefinition tpl = ResumeTemplateCatalog.resolveOrDefault(entity.getTemplateCode());
        return toDetailView(entity, tpl, evaluation, Math.max(1, versionCount));
    }

    @Transactional
    public ResumeDetailView duplicateResume(UUID ownerId, UUID resumeId) {
        ResumeEntity source = requireOwnedResume(ownerId, resumeId);
        ResumeContent content = source.getCurrentContent() != null ? source.getCurrentContent().normalized() : ResumeContent.empty();
        TemplateDefinition tpl = ResumeTemplateCatalog.resolveOrDefault(source.getTemplateCode());

        UUID newId = UuidV7.next();
        UUID v1Id = UuidV7.next();
        ResumeEntity copy = new ResumeEntity();
        copy.setId(newId);
        copy.setUserId(ownerId);
        copy.setTitle(truncate("Copy of " + source.getTitle(), 150));
        copy.setType(source.getType());
        copy.setStatus("DRAFT");
        copy.setTemplateCode(tpl.code());
        copy.setCurrentVersionId(v1Id);
        copy.setCurrentContent(content);
        copy.setSchemaVersion(1);
        copy.setTargetRole(source.getTargetRole());
        copy.setTargetJobDescription(source.getTargetJobDescription());
        copy.setTargetJobUrl(source.getTargetJobUrl());
        copy.setSourceFileId(source.getSourceFileId());
        copy.setAtsScore(source.getAtsScore());
        copy.setLastAnalyzedAt(source.getLastAnalyzedAt());
        copy.setAiChangeLog(source.getAiChangeLog());
        resumeRepo.saveAndFlush(copy);

        versionRepo.save(createVersionEntity(v1Id, newId, 1, content, "DUPLICATE", ownerId));
        AnalysisResult eval = evaluateContent(content, copy.getTargetRole(), copy.getTargetJobDescription());
        return toDetailView(copy, tpl, eval, 1);
    }

    @Transactional
    public void deleteResume(UUID ownerId, UUID resumeId) {
        ResumeEntity entity = requireOwnedResume(ownerId, resumeId);
        entity.setDeletedAt(Instant.now());
        resumeRepo.save(entity);
    }

    @Transactional(readOnly = true)
    public List<ResumeVersionView> listVersions(UUID ownerId, UUID resumeId) {
        requireOwnedResume(ownerId, resumeId);
        return versionRepo.findByResumeIdOrderByNumberDesc(resumeId).stream()
            .map(v -> new ResumeVersionView(v.getId(), v.getNumber(), v.getReason(), v.getCreatedAt()))
            .toList();
    }

    @Transactional
    public ResumeDetailView restoreVersion(UUID ownerId, UUID resumeId, UUID versionId) {
        ResumeEntity entity = requireOwnedResume(ownerId, resumeId);
        ResumeVersionEntity target = versionRepo.findByIdAndResumeId(versionId, resumeId)
            .orElseThrow(() -> DomainException.missing("Resume version"));
        int nextNum = versionRepo.findFirstByResumeIdOrderByNumberDesc(resumeId)
            .map(v -> v.getNumber() + 1)
            .orElse(1);
        UUID newVersionId = UuidV7.next();
        ResumeContent restored = target.getContent() != null ? target.getContent().normalized() : ResumeContent.empty();
        versionRepo.save(createVersionEntity(newVersionId, resumeId, nextNum, restored, "RESTORE", ownerId));

        entity.setCurrentVersionId(newVersionId);
        entity.setCurrentContent(restored);
        AnalysisResult eval = evaluateContent(restored, entity.getTargetRole(), entity.getTargetJobDescription());
        entity.setAtsScore(eval.overallScore());
        entity.setLastAnalyzedAt(Instant.now());
        resumeRepo.save(entity);

        TemplateDefinition tpl = ResumeTemplateCatalog.resolveOrDefault(entity.getTemplateCode());
        return toDetailView(entity, tpl, eval, nextNum);
    }

    // --- Live ATS Score ---

    @Transactional
    public ScoreEvaluationView scoreResume(UUID ownerId, UUID resumeId, String overrideTargetRole, String overrideJd) {
        ResumeEntity entity = requireOwnedResume(ownerId, resumeId);
        ResumeContent content = entity.getCurrentContent() != null ? entity.getCurrentContent().normalized() : ResumeContent.empty();
        String role = firstNonBlank(overrideTargetRole, entity.getTargetRole(), content.careerTarget().targetRole());
        String jd = firstNonBlank(overrideJd, entity.getTargetJobDescription(), null);
        AnalysisResult result = evaluateContent(content, role, jd);
        entity.setAtsScore(result.overallScore());
        entity.setLastAnalyzedAt(Instant.now());
        resumeRepo.save(entity);
        return toScoreView(result);
    }

    public ScoreEvaluationView previewScore(ResumeContent rawContent, String targetRole, String jobDescription) {
        ResumeContent content = rawContent != null ? rawContent.normalized() : ResumeContent.empty();
        String role = firstNonBlank(targetRole, content.careerTarget().targetRole(), content.contact().targetRoleTitle());
        return toScoreView(evaluateContent(content, role, jobDescription));
    }

    // --- Import & Quick Tailor Flows ---

    @Transactional
    public ResumeDetailView importFromUpload(
            UUID ownerId,
            UUID existingFileId,
            byte[] uploadedBytes,
            String mimeType,
            String fileName,
            String templateCode,
            String title) {
        ParsedResumeSource source = resolveSourceFromUpload(ownerId, existingFileId, uploadedBytes, mimeType, fileName, null);
        TemplateDefinition tpl = requireValidTemplate(templateCode);
        ResumeContent content = prefillContactFallbacks(ownerId, source.content());

        AnalysisResult eval = evaluateContent(content, content.careerTarget().targetRole(), null);
        UUID resumeId = UuidV7.next();
        UUID v1Id = UuidV7.next();
        String finalTitle = (title != null && !title.isBlank())
            ? title.strip()
            : deriveTitle(content, stripExtension(source.fileName()));

        ResumeEntity entity = new ResumeEntity();
        entity.setId(resumeId);
        entity.setUserId(ownerId);
        entity.setTitle(truncate(finalTitle, 150));
        entity.setType("UPLOADED");
        entity.setStatus("DRAFT");
        entity.setTemplateCode(tpl.code());
        entity.setCurrentVersionId(v1Id);
        entity.setCurrentContent(content);
        entity.setSchemaVersion(1);
        entity.setTargetRole(truncateNullable(content.careerTarget().targetRole(), 150));
        entity.setSourceFileId(source.fileId());
        entity.setAtsScore(eval.overallScore());
        entity.setLastAnalyzedAt(Instant.now());
        entity.setAiChangeLog(List.of());
        resumeRepo.saveAndFlush(entity);

        versionRepo.save(createVersionEntity(v1Id, resumeId, 1, content, "IMPORTED", ownerId));
        return toDetailView(entity, tpl, eval, 1);
    }

    @Transactional
    public QuickTailorView quickTailor(UUID ownerId, QuickTailorCommand cmd) {
        if (cmd.jobDescription() == null || cmd.jobDescription().isBlank()) {
            throw DomainException.invalid("Target job description is required to tailor your resume.");
        }

        ResumeContent sourceContent;
        UUID sourceFileId = null;
        String defaultTitle;

        if (cmd.sourceResumeId() != null) {
            ResumeEntity sourceResume = requireOwnedResume(ownerId, cmd.sourceResumeId());
            sourceContent = sourceResume.getCurrentContent() != null
                ? sourceResume.getCurrentContent().normalized()
                : ResumeContent.empty();
            sourceFileId = sourceResume.getSourceFileId();
            defaultTitle = sourceResume.getTitle();
        } else if (cmd.fileId() != null || (cmd.uploadedBytes() != null && cmd.uploadedBytes().length > 0)) {
            ParsedResumeSource parsedSource = resolveSourceFromUpload(
                ownerId, cmd.fileId(), cmd.uploadedBytes(), cmd.mimeType(), cmd.fileName(), cmd.targetRole()
            );
            sourceContent = prefillContactFallbacks(ownerId, parsedSource.content());
            sourceFileId = parsedSource.fileId();
            defaultTitle = stripExtension(parsedSource.fileName());
        } else {
            throw DomainException.invalid("Upload a resume file or provide fileId or sourceResumeId before tailoring.");
        }

        UUID resumeId = UuidV7.next();
        TailoringOutcome outcome = tailoringEngine.tailor(sourceContent, cmd.targetRole(), cmd.jobDescription());

        ResumeContent finalContent = outcome.tailoredContent();
        List<ResumeChangeLogItem> changeLog = new ArrayList<>(outcome.changeLog());
        boolean aiEnhanced = false;

        String resolvedRole = firstNonBlank(cmd.targetRole(), finalContent.careerTarget().targetRole(), finalContent.contact().targetRoleTitle());
        Optional<ResumeAiAssistPort.TailoredAiPatch> aiPatch = aiAssistPort.enhanceQuickTailor(
            ownerId, resumeId, finalContent, resolvedRole, cmd.jobDescription()
        );
        if (aiPatch.isPresent()) {
            ResumeAiAssistPort.TailoredAiPatch patch = aiPatch.get();
            finalContent = applyAiPatchSafely(finalContent, patch, changeLog);
            aiEnhanced = true;
        }

        AnalysisResult finalEval = evaluateContent(finalContent, resolvedRole, cmd.jobDescription());
        int scoreAfter = Math.max(outcome.scoreAfter(), finalEval.overallScore());

        TemplateDefinition tpl = requireValidTemplate(
            (cmd.templateCode() != null && !cmd.templateCode().isBlank())
                ? cmd.templateCode()
                : ResumeTemplateCatalog.DEFAULT_TEMPLATE_CODE
        );
        String finalTitle = (cmd.title() != null && !cmd.title().isBlank())
            ? cmd.title().strip()
            : (!resolvedRole.isBlank() ? resolvedRole + " — Tailored" : defaultTitle + " — Tailored");

        UUID v1Id = UuidV7.next();
        ResumeEntity tailored = new ResumeEntity();
        tailored.setId(resumeId);
        tailored.setUserId(ownerId);
        tailored.setTitle(truncate(finalTitle, 150));
        tailored.setType("TAILORED");
        tailored.setStatus("READY");
        tailored.setTemplateCode(tpl.code());
        tailored.setCurrentVersionId(v1Id);
        tailored.setCurrentContent(finalContent);
        tailored.setSchemaVersion(1);
        tailored.setTargetRole(truncateNullable(resolvedRole, 150));
        tailored.setTargetJobDescription(cmd.jobDescription().strip());
        tailored.setTargetJobUrl(truncateNullable(cmd.jobPostingUrl() != null ? cmd.jobPostingUrl().strip() : null, 500));
        tailored.setSourceFileId(sourceFileId);
        tailored.setAtsScore(scoreAfter);
        tailored.setLastAnalyzedAt(Instant.now());
        tailored.setAiChangeLog(changeLog);
        resumeRepo.saveAndFlush(tailored);

        versionRepo.save(createVersionEntity(v1Id, resumeId, 1, finalContent, "QUICK_TAILOR", ownerId));

        ResumeDetailView detail = toDetailView(tailored, tpl, finalEval, 1);
        return new QuickTailorView(
            detail,
            outcome.scoreBefore(),
            scoreAfter,
            scoreAfter - outcome.scoreBefore(),
            aiEnhanced,
            changeLog
        );
    }

    // --- Interactive Builder Assistants ---

    public BulletImprovementView improveBullets(UUID ownerId, List<String> bullets, String contextTitle, String targetRole) {
        if (bullets == null || bullets.isEmpty()) {
            throw DomainException.invalid("Provide at least one bullet point to improve.");
        }
        Optional<List<ImprovedBullet>> aiResult = aiAssistPort.improveBulletsWithAi(ownerId, bullets, contextTitle, targetRole);
        if (aiResult.isPresent() && !aiResult.get().isEmpty()) {
            return new BulletImprovementView(true, aiResult.get());
        }
        return new BulletImprovementView(false, assistantEngine.improveBullets(bullets, contextTitle, targetRole));
    }

    public SkillSuggestions suggestSkills(ResumeContent content, String targetRole, int limit) {
        return assistantEngine.suggestSkills(content, targetRole, limit);
    }

    public StructuredProjectOutput structureProject(
            String projectName,
            String projectType,
            String role,
            String whatDidYouDo,
            String result,
            List<String> toolsAndSkills) {
        if ((whatDidYouDo == null || whatDidYouDo.isBlank()) && (projectName == null || projectName.isBlank())) {
            throw DomainException.invalid("Describe what you did or provide a project name.");
        }
        return assistantEngine.structureProject(projectName, projectType, role, whatDidYouDo, result, toolsAndSkills);
    }

    public List<CareerRoleSuggestion> suggestCareerTargets(
            ResumeContent content,
            List<String> workInterests,
            List<String> opportunityPriorities,
            int limit) {
        return assistantEngine.suggestCareerTargets(content, workInterests, opportunityPriorities, limit);
    }

    public SummaryGenerationView generateSummaries(
            UUID ownerId, ResumeContent content, String targetRole, String level) {
        Optional<List<SummaryOption>> aiOptions = aiAssistPort.generateSummariesWithAi(ownerId, content, targetRole, level);
        if (aiOptions.isPresent() && !aiOptions.get().isEmpty()) {
            return new SummaryGenerationView(true, aiOptions.get());
        }
        return new SummaryGenerationView(false, assistantEngine.generateSummaries(content, targetRole, level));
    }

    // --- Binary Exports (PDF & DOCX) ---

    @Transactional
    public ExportArtifactView exportResume(UUID ownerId, UUID resumeId, String formatRaw, String templateOverride) {
        ResumeEntity entity = requireOwnedResume(ownerId, resumeId);
        String format = normalizeExportFormat(formatRaw);
        TemplateDefinition tpl = requireValidTemplate(
            (templateOverride != null && !templateOverride.isBlank()) ? templateOverride : entity.getTemplateCode()
        );

        Optional<ResumeExportEntity> cached = exportRepo.findByVersionIdAndTemplateCodeAndFormat(
            entity.getCurrentVersionId(), tpl.code(), format
        );
        if (cached.isPresent() && cached.get().getContentBytes() != null && cached.get().getContentBytes().length > 0) {
            return toExportView(cached.get());
        }

        ResumeContent content = entity.getCurrentContent() != null ? entity.getCurrentContent().normalized() : ResumeContent.empty();
        byte[] bytes = "DOCX".equals(format)
            ? docxRenderer.render(content, tpl)
            : pdfRenderer.render(content, tpl);
        String mimeType = "DOCX".equals(format) ? MIME_DOCX : MIME_PDF;
        String fileName = ExportFormattingHelper.buildDownloadFilename(content, tpl, format);
        String sha256 = sha256Hex(bytes);

        ResumeExportEntity export = new ResumeExportEntity();
        export.setId(UuidV7.next());
        export.setOwnerId(ownerId);
        export.setResumeId(entity.getId());
        export.setVersionId(entity.getCurrentVersionId());
        export.setTemplateCode(tpl.code());
        export.setFormat(format);
        export.setFileId(UuidV7.next());
        export.setJobId(UuidV7.next());
        export.setReservationId(UuidV7.next());
        export.setStatus("READY");
        export.setFileName(truncate(fileName, 255));
        export.setMimeType(mimeType);
        export.setFileSize(bytes.length);
        export.setSha256(sha256);
        export.setContentBytes(bytes);
        exportRepo.save(export);

        return toExportView(export);
    }

    @Transactional(readOnly = true)
    public List<ExportMetadataView> listExports(UUID ownerId, UUID resumeId) {
        requireOwnedResume(ownerId, resumeId);
        return exportRepo.findByOwnerIdAndResumeIdOrderByCreatedAtDesc(ownerId, resumeId).stream()
            .map(e -> new ExportMetadataView(
                e.getId(), e.getVersionId(), e.getTemplateCode(), e.getFormat(),
                e.getFileName(), e.getMimeType(), e.getFileSize(), e.getSha256(),
                e.getStatus(), e.createdAt
            ))
            .toList();
    }

    @Transactional(readOnly = true)
    public ExportArtifactView downloadExport(UUID ownerId, UUID resumeId, UUID exportId) {
        requireOwnedResume(ownerId, resumeId);
        ResumeExportEntity export = exportRepo.findByIdAndOwnerIdAndResumeId(exportId, ownerId, resumeId)
            .orElseThrow(() -> DomainException.missing("Resume export"));
        return toExportView(export);
    }

    // --- GDPR DataParticipant ---

    @Override
    public String module() {
        return "resume";
    }

    @Override
    @Transactional(readOnly = true)
    public Object exportData(UUID owner) {
        return Map.of("resumes", listResumes(owner));
    }

    @Override
    @Transactional
    public void eraseData(UUID owner) {
        resumeRepo.deleteByUserId(owner);
    }

    // --- Helpers ---

    private ParsedResumeSource resolveSourceFromUpload(
            UUID ownerId,
            UUID existingFileId,
            byte[] uploadedBytes,
            String mimeType,
            String fileName,
            String targetRole) {
        UploadedFileData fileData;
        if (existingFileId != null) {
            fileData = analysisApi.uploadedFile(ownerId, existingFileId)
                .orElseThrow(() -> DomainException.missing("Uploaded resume file"));
        } else {
            parser.validateMagicBytes(uploadedBytes, mimeType);
            fileData = analysisApi.storeUploadedFile(ownerId, uploadedBytes, mimeType, fileName);
        }

        ParsedDocument parsed = parser.parse(fileData.contentBytes(), fileData.mimeType());
        ResumeContent structured = contentMapper.fromParsedDocument(parsed, targetRole);
        return new ParsedResumeSource(fileData.fileId(), fileData.fileName(), structured);
    }

    private ResumeContent applyAiPatchSafely(
            ResumeContent base,
            ResumeAiAssistPort.TailoredAiPatch patch,
            List<ResumeChangeLogItem> changeLog) {
        ResumeContent updated = base;
        if (patch.targetedSummary() != null && !patch.targetedSummary().isBlank()) {
            String prevSummary = base.summary();
            updated = updated.withSummary(patch.targetedSummary().strip());
            changeLog.add(new ResumeChangeLogItem(
                "AI_SUMMARY",
                "AI Summary Targeted",
                patch.summaryChangeNote() != null && !patch.summaryChangeNote().isBlank()
                    ? patch.summaryChangeNote().strip()
                    : "AI refined your summary to emphasize role-relevant impact.",
                prevSummary,
                updated.summary()
            ));
        }

        // Preserve verified skill set: reorder base skills according to AI priority without inventing new ones
        if (patch.prioritizedCoreSkills() != null && !patch.prioritizedCoreSkills().isEmpty()) {
            Set<String> verifiedLower = new HashSet<>();
            base.skills().coreSkills().forEach(s -> verifiedLower.add(s.toLowerCase(Locale.ROOT)));
            LinkedHashSet<String> reordered = new LinkedHashSet<>();
            for (String s : patch.prioritizedCoreSkills()) {
                if (s != null && verifiedLower.contains(s.toLowerCase(Locale.ROOT).strip())) {
                    reordered.add(s.strip());
                }
            }
            reordered.addAll(base.skills().coreSkills());
            updated = updated.withSkills(new SkillsSection(
                new ArrayList<>(reordered),
                updated.skills().professionalSkills(),
                updated.skills().languages(),
                updated.skills().skillCategories()
            ));
        }

        if (patch.refinedExperienceBullets() != null && !patch.refinedExperienceBullets().isEmpty()) {
            List<ExperienceItem> exps = new ArrayList<>(updated.experience());
            for (ResumeAiAssistPort.ExperienceBulletGroup group : patch.refinedExperienceBullets()) {
                int idx = group.index();
                if (idx >= 0 && idx < exps.size() && group.bullets() != null && !group.bullets().isEmpty()) {
                    ExperienceItem orig = exps.get(idx);
                    List<String> cleanBullets = group.bullets().stream()
                        .filter(b -> b != null && !b.isBlank())
                        .map(String::strip)
                        .toList();
                    if (!cleanBullets.isEmpty()) {
                        exps.set(idx, new ExperienceItem(
                            orig.id(), orig.jobTitle(), orig.company(), orig.employmentType(),
                            orig.customEmploymentType(), orig.location(), orig.startMonth(),
                            orig.startYear(), orig.endMonth(), orig.endYear(), orig.currentlyWorking(),
                            cleanBullets, orig.contextNote()
                        ));
                    }
                }
            }
            updated = updated.withExperience(exps);
        }
        return updated.normalized();
    }

    private ResumeContent prefillAccountContact(UUID ownerId, ResumeContent content) {
        return prefillContactFallbacks(ownerId, content);
    }

    private ResumeContent prefillContactFallbacks(UUID ownerId, ResumeContent content) {
        Contact c = content.contact();
        if (!c.fullName().isBlank() && !c.email().isBlank()) {
            return content;
        }
        try {
            AccountApi.Profile profile = accountApi.profile(ownerId);
            IdentityApi.UserSummary user = identityApi.user(ownerId);
            return content.withContact(new Contact(
                !c.fullName().isBlank() ? c.fullName() : safe(profile != null ? profile.fullName() : null),
                !c.targetRoleTitle().isBlank() ? c.targetRoleTitle() : safe(profile != null ? profile.headline() : null),
                !c.email().isBlank() ? c.email() : safe(user != null ? user.email() : null),
                c.phone(),
                c.city(),
                c.state(),
                c.zipCode(),
                !c.country().isBlank() ? c.country() : safe(profile != null ? profile.country() : null),
                c.githubOrPortfolio(),
                c.linkedinUrl(),
                c.websiteUrl()
            ));
        } catch (Exception ignored) {
            return content;
        }
    }

    private AnalysisResult evaluateContent(ResumeContent content, String targetRole, String jobDescription) {
        ParsedDocument doc = contentMapper.toParsedDocument(content);
        return scoreEngine.analyze(doc, targetRole, jobDescription);
    }

    private ResumeEntity requireOwnedResume(UUID ownerId, UUID resumeId) {
        return resumeRepo.findByIdAndUserIdAndDeletedAtIsNull(resumeId, ownerId)
            .orElseThrow(() -> DomainException.missing("Resume"));
    }

    private TemplateDefinition requireValidTemplate(String rawCode) {
        if (rawCode == null || rawCode.isBlank()) {
            return ResumeTemplateCatalog.resolveOrDefault(ResumeTemplateCatalog.DEFAULT_TEMPLATE_CODE);
        }
        return ResumeTemplateCatalog.find(rawCode)
            .orElseThrow(() -> DomainException.invalid("Unknown resume template: " + rawCode));
    }

    private static String normalizeExportFormat(String raw) {
        if (raw == null || raw.isBlank()) return "PDF";
        String upper = raw.strip().toUpperCase(Locale.ROOT);
        if (!"PDF".equals(upper) && !"DOCX".equals(upper)) {
            throw DomainException.invalid("Unsupported export format: " + raw + ". Allowed: PDF, DOCX.");
        }
        return upper;
    }

    private ResumeVersionEntity createVersionEntity(
            UUID id, UUID resumeId, int number, ResumeContent content, String reason, UUID createdBy) {
        ResumeVersionEntity v = new ResumeVersionEntity();
        v.setId(id);
        v.setResumeId(resumeId);
        v.setNumber(number);
        v.setContent(content);
        v.setSchemaVersion(1);
        v.setReason(reason);
        v.setCreatedBy(createdBy);
        return v;
    }

    private TemplateView toTemplateView(TemplateDefinition def, Map<String, Object> dbPreviewConfig) {
        Map<String, Object> styleMap = new LinkedHashMap<>();
        if (dbPreviewConfig != null && !dbPreviewConfig.isEmpty()) {
            styleMap.putAll(dbPreviewConfig);
        }
        var s = def.style();
        styleMap.put("layoutStyle", s.layoutStyle());
        styleMap.put("fontFamily", s.fontFamily());
        styleMap.put("headingFontFamily", s.headingFontFamily());
        styleMap.put("accentColor", s.accentColor());
        styleMap.put("secondaryColor", s.secondaryColor());
        styleMap.put("textColor", s.textColor());
        styleMap.put("mutedColor", s.mutedColor());
        styleMap.put("headerAlignment", s.headerAlignment().name());
        styleMap.put("dividerStyle", s.dividerStyle().name());
        styleMap.put("bulletSymbol", s.bulletSymbol());
        styleMap.put("density", s.density().name());
        styleMap.put("defaultSectionOrder", s.defaultSectionOrder());

        return new TemplateView(
            def.code(),
            def.name(),
            def.badge(),
            def.tagline(),
            def.description(),
            def.category(),
            def.supportsAts(),
            def.premiumOnly(),
            def.sortOrder(),
            "/api/v1/resume-templates/" + def.code() + "/preview.svg",
            styleMap
        );
    }

    private ResumeDetailView toDetailView(
            ResumeEntity e,
            TemplateDefinition tpl,
            AnalysisResult eval,
            int versionCount) {
        return new ResumeDetailView(
            e.getId(),
            e.getTitle(),
            e.getType(),
            e.getStatus(),
            e.getTemplateCode(),
            toTemplateView(tpl, null),
            e.getTargetRole(),
            e.getTargetJobDescription(),
            e.getTargetJobUrl(),
            e.getSourceFileId(),
            e.getCurrentVersionId(),
            versionCount,
            e.getCurrentContent(),
            toScoreView(eval),
            e.getAiChangeLog(),
            e.createdAt,
            e.updatedAt
        );
    }

    private ScoreEvaluationView toScoreView(AnalysisResult r) {
        return new ScoreEvaluationView(
            r.overallScore(),
            r.atsScore(),
            r.contentScore(),
            r.formattingScore(),
            r.jdMatchScore(),
            r.strengths(),
            r.areasToImprove(),
            r.keywords(),
            r.missingKeywords()
        );
    }

    private ExportArtifactView toExportView(ResumeExportEntity e) {
        return new ExportArtifactView(
            e.getId(),
            e.getResumeId(),
            e.getVersionId(),
            e.getTemplateCode(),
            e.getFormat(),
            e.getFileName(),
            e.getMimeType(),
            e.getFileSize(),
            e.getSha256(),
            e.getStatus(),
            "/api/v1/resumes/" + e.getResumeId() + "/exports/" + e.getId() + "/download",
            e.getContentBytes(),
            e.createdAt
        );
    }

    private static String sha256Hex(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new DomainException(ErrorCode.INTERNAL_ERROR, "SHA-256 unavailable.");
        }
    }

    private static String deriveTitle(ResumeContent c, String fallback) {
        String name = c.contact().fullName();
        String role = !c.careerTarget().targetRole().isBlank() ? c.careerTarget().targetRole() : c.contact().targetRoleTitle();
        if (!name.isBlank() && !role.isBlank()) return name + " — " + role;
        if (!name.isBlank()) return name + " Resume";
        if (!role.isBlank()) return role + " Resume";
        return fallback;
    }

    private static String stripExtension(String fileName) {
        if (fileName == null || fileName.isBlank()) return "Imported Resume";
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }

    private static String firstNonBlank(String a, String b, String c) {
        if (a != null && !a.isBlank()) return a.strip();
        if (b != null && !b.isBlank()) return b.strip();
        if (c != null && !c.isBlank()) return c.strip();
        return "";
    }

    private static String safe(String s) {
        return s != null ? s : "";
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static String truncateNullable(String s, int max) {
        if (s == null || s.isBlank()) return null;
        return s.length() <= max ? s : s.substring(0, max);
    }

    // --- Commands & Views ---

    public record CreateResumeCommand(
        String title,
        String templateCode,
        String targetRole,
        boolean prefillFromAccount,
        ResumeContent content
    ) {}

    public record UpdateResumeCommand(
        String title,
        String templateCode,
        String status,
        String targetRole,
        String targetJobDescription,
        String targetJobUrl,
        ResumeContent content,
        boolean createVersionSnapshot,
        String versionReason
    ) {}

    public record QuickTailorCommand(
        UUID sourceResumeId,
        UUID fileId,
        byte[] uploadedBytes,
        String mimeType,
        String fileName,
        String targetRole,
        String jobDescription,
        String jobPostingUrl,
        String templateCode,
        String title
    ) {}

    @io.swagger.v3.oas.annotations.media.Schema(name = "ResumeTemplateDto", description = "Resume template specification with layoutConfig design tokens and SVG thumbnail path")
    public record TemplateView(
        @io.swagger.v3.oas.annotations.media.Schema(description = "Unique template code", example = "ATS_MODERN_PROFESSIONAL")
        String code,
        @io.swagger.v3.oas.annotations.media.Schema(description = "Human-readable template display name", example = "ATS Modern Professional")
        String name,
        @io.swagger.v3.oas.annotations.media.Schema(description = "UI pill badge", example = "Best for ATS")
        String badge,
        String tagline,
        String description,
        String category,
        boolean supportsAts,
        boolean premiumOnly,
        int sortOrder,
        @io.swagger.v3.oas.annotations.media.Schema(description = "Public backend SVG thumbnail path", example = "/api/v1/resume-templates/ATS_MODERN_PROFESSIONAL/preview.svg")
        String previewUrl,
        @io.swagger.v3.oas.annotations.media.Schema(description = "Dynamic styling tokens controlling frontend Live Preview layout, colors, alignment, section order, and typography")
        Map<String, Object> layoutConfig
    ) {}

    public record ScoreEvaluationView(
        int overallScore,
        int atsScore,
        int contentScore,
        int formattingScore,
        Integer jdMatchScore,
        List<String> strengths,
        List<String> areasToImprove,
        List<String> keywords,
        List<String> missingKeywords
    ) {}

    public record ResumeSummaryView(
        UUID id,
        String title,
        String type,
        String status,
        String templateCode,
        String templateName,
        String targetRole,
        Integer atsScore,
        UUID currentVersionId,
        Instant updatedAt,
        Instant createdAt
    ) {}

    public record ResumeDetailView(
        UUID id,
        String title,
        String type,
        String status,
        String templateCode,
        TemplateView template,
        String targetRole,
        String targetJobDescription,
        String targetJobUrl,
        UUID sourceFileId,
        UUID currentVersionId,
        int versionCount,
        ResumeContent content,
        ScoreEvaluationView atsEvaluation,
        List<ResumeChangeLogItem> aiChangeLog,
        Instant createdAt,
        Instant updatedAt
    ) {}

    public record ResumeVersionView(
        UUID id,
        int number,
        String reason,
        Instant createdAt
    ) {}

    public record QuickTailorView(
        ResumeDetailView resume,
        int scoreBefore,
        int scoreAfter,
        int scoreDelta,
        boolean aiEnhanced,
        List<ResumeChangeLogItem> changeLog
    ) {}

    public record BulletImprovementView(
        boolean aiEnhanced,
        List<ImprovedBullet> bullets
    ) {}

    public record SummaryGenerationView(
        boolean aiEnhanced,
        List<SummaryOption> options
    ) {}

    public record ExportMetadataView(
        UUID exportId,
        UUID versionId,
        String templateCode,
        String format,
        String fileName,
        String mimeType,
        long fileSize,
        String sha256,
        String status,
        Instant createdAt
    ) {}

    public record ExportArtifactView(
        UUID exportId,
        UUID resumeId,
        UUID versionId,
        String templateCode,
        String format,
        String fileName,
        String mimeType,
        long fileSize,
        String sha256,
        String status,
        String downloadUrl,
        byte[] contentBytes,
        Instant createdAt
    ) {}

    private record ParsedResumeSource(UUID fileId, String fileName, ResumeContent content) {}
}
