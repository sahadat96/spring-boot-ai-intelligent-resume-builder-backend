package com.opticareer.app.modules.resume.api;

import com.opticareer.app.modules.analysis.parsing.DocumentParserService;
import com.opticareer.app.modules.resume.application.ResumeBuilderService;
import com.opticareer.app.modules.resume.application.ResumeBuilderService.*;
import com.opticareer.app.modules.resume.domain.ResumeBuilderAssistantEngine.*;
import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.shared.error.DomainException;
import com.opticareer.app.shared.error.ErrorCode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.headers.Header;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Tag(
    name = "Resume Builder",
    description = """
        End-to-end 8-step Resume Builder, Quick Tailor, Live ATS Scoring, AI/Algorithmic Writing Assistants,
        Immutable Version History, and ATS-safe PDF & DOCX Export endpoints.

        **Supported Integration Workflows:**
        1. **Templates:** Load `GET /api/v1/resume-templates` (public) for the 6 curated templates, live preview style tokens, and card SVG thumbnails.
        2. **Build From Scratch:** Call `POST /api/v1/resumes` (with `prefillFromAccount: true`) -> save edits on each step via `PUT /api/v1/resumes/{id}` or score live drafts via `POST /api/v1/resumes/preview-score`.
        3. **Step Assistants:** Use `/api/v1/resumes/assist/*` for `Improve with AI`, `Suggest missing skills`, `Help me structure a project`, `Show role suggestions`, and `Generate with AI` summaries.
        4. **Quick Tailor:** Call `POST /api/v1/resumes/quick-tailor` (`multipart/form-data`) or `/quick-tailor/json` with an uploaded resume / `fileId` / `sourceResumeId` and `jobDescription`.
        5. **Download PDF / DOCX:** Call `GET /api/v1/resumes/{id}/download?format=PDF|DOCX` for direct file download, or `POST /api/v1/resumes/{id}/export` to persist export metadata first.
        """)
@RestController
@RequestMapping("/api/v1/resumes")
public class ResumeBuilderController {

    private final ResumeBuilderService service;

    public ResumeBuilderController(ResumeBuilderService service) {
        this.service = service;
    }

    // --- OpenAPI / Swagger Request & Response DTOs ---

    @Schema(name = "CreateResumeRequest", description = "Create a new guided resume draft from scratch")
    public record CreateResumeRequest(
        @Schema(description = "Optional custom resume title", example = "Sahadat Hossain — DevOps Engineer", maxLength = 150)
        @Size(max = 150) String title,

        @Schema(description = "Selected template code (defaults to ATS_MODERN_PROFESSIONAL)", example = "ATS_MODERN_PROFESSIONAL")
        @Size(max = 50) String templateCode,

        @Schema(description = "Target role headline", example = "DevOps Engineer", maxLength = 150)
        @Size(max = 150) String targetRole,

        @Schema(description = "Automatically populate empty contact name/email/country from the signed-in user's account", example = "true")
        Boolean prefillFromAccount,

        @Schema(description = "Optional initial resume content; omit or pass empty fields when starting blank")
        ResumeContent content
    ) {}

    @Schema(name = "UpdateResumeRequest", description = "Save draft or publish updates across any step of the 8-step builder")
    public record UpdateResumeRequest(
        @Schema(description = "Resume title", example = "Sahadat Hossain — DevOps Engineer", maxLength = 150)
        @Size(max = 150) String title,

        @Schema(description = "Template code (switches preview and future exports immediately)", example = "ATS_MODERN_PROFESSIONAL")
        @Size(max = 50) String templateCode,

        @Schema(description = "Workflow status", example = "DRAFT", allowableValues = {"DRAFT", "READY", "ARCHIVED"})
        String status,

        @Schema(description = "Target role title", example = "DevOps Engineer", maxLength = 150)
        @Size(max = 150) String targetRole,

        @Schema(description = "Optional target job description for ongoing JD alignment scoring", maxLength = 15000)
        @Size(max = 15000) String targetJobDescription,

        @Schema(description = "Optional job posting link", maxLength = 500)
        @Size(max = 500) String targetJobUrl,

        @Schema(description = "Full structured resume content payload (contact, summary, education, skills, experience, projects, careerTarget, certifications, professionalTraining)")
        ResumeContent content,

        @Schema(description = "Force creation of a named immutable version snapshot even if content JSON did not change", example = "false")
        Boolean createVersionSnapshot,

        @Schema(description = "Optional version reason tag (e.g. SAVE, MANUAL_CHECKPOINT)", example = "SAVE", maxLength = 20)
        @Size(max = 20) String versionReason
    ) {}

    @Schema(name = "PreviewScoreRequest", description = "Evaluate deterministic Live Preview ATS score on unsaved draft content")
    public record PreviewScoreRequest(
        @Schema(description = "Current resume content from editor state")
        ResumeContent content,

        @Schema(description = "Optional target role title", example = "DevOps Engineer", maxLength = 150)
        @Size(max = 150) String targetRole,

        @Schema(description = "Optional target job description text", maxLength = 15000)
        @Size(max = 15000) String jobDescription
    ) {}

    @Schema(name = "QuickTailorJsonRequest", description = "Tailor an existing uploaded file (fileId) or saved resume (sourceResumeId) toward a target job description")
    public record QuickTailorJsonRequest(
        @Schema(description = "Existing saved resume UUID in workspace to tailor")
        UUID sourceResumeId,

        @Schema(description = "Previously uploaded file UUID from POST /api/v1/resume-analysis/upload")
        UUID fileId,

        @Schema(description = "Optional explicit target role title", example = "DevOps Engineer", maxLength = 150)
        @Size(max = 150) String targetRole,

        @Schema(description = "Target job description text*", example = "DevOps Engineer at CloudCore — CI/CD pipelines, Kubernetes, Terraform, AWS, Docker.", maxLength = 15000)
        @NotBlank @Size(max = 15000) String jobDescription,

        @Schema(description = "Optional job posting URL", example = "https://careers.company.com/job/devops", maxLength = 500)
        @Size(max = 500) String jobPostingUrl,

        @Schema(description = "Preferred output template code (defaults to ATS_MODERN_PROFESSIONAL)", example = "ATS_MODERN_PROFESSIONAL")
        @Size(max = 50) String templateCode,

        @Schema(description = "Optional custom title for the generated tailored resume", maxLength = 150)
        @Size(max = 150) String title
    ) {}

    @Schema(name = "ImproveBulletsRequest", description = "Enhance experience or academic achievement bullets with strong action verbs")
    public record ImproveBulletsRequest(
        @Schema(description = "List of bullet points to refine")
        @NotEmpty @Size(max = 20) List<@NotBlank @Size(max = 500) String> bullets,

        @Schema(description = "Role or section context (e.g. Cloud Operations Intern or Bachelor of Science)", example = "Cloud Operations Intern", maxLength = 150)
        @Size(max = 150) String contextTitle,

        @Schema(description = "Target job role", example = "DevOps Engineer", maxLength = 150)
        @Size(max = 150) String targetRole
    ) {}

    @Schema(name = "SuggestSkillsRequest", description = "Suggest relevant core and professional skills based on resume context and target role")
    public record SuggestSkillsRequest(
        @Schema(description = "Current resume content (experience, projects, education, existing skills)")
        ResumeContent content,

        @Schema(description = "Target job title", example = "DevOps Engineer", maxLength = 150)
        @Size(max = 150) String targetRole,

        @Schema(description = "Maximum suggestions per list (3-12)", example = "6")
        @Min(3) @Max(12) Integer limit
    ) {}

    @Schema(name = "StructureProjectRequest", description = "Transform raw project notes from Step 5 Project Finder into ATS-ready summary, bullets, and skills")
    public record StructureProjectRequest(
        @Schema(description = "Optional project name (auto-derived if omitted)", example = "Cloud Automation Pipeline", maxLength = 150)
        @Size(max = 150) String projectName,

        @Schema(description = "Project category", example = "Academic Project", maxLength = 60)
        @Size(max = 60) String projectType,

        @Schema(description = "User's role in the project", example = "Team Developer", maxLength = 100)
        @Size(max = 100) String role,

        @Schema(description = "What did you personally do in this project?", example = "I researched Kubernetes autoscaling, organized cluster metrics in Excel, and presented deployment architecture with my team.", maxLength = 3000)
        @Size(max = 3000) String whatDidYouDo,

        @Schema(description = "Optional measurable outcome or result", example = "Reduced staging deployment latency by 35%", maxLength = 1500)
        @Size(max = 1500) String result,

        @Schema(description = "Tools or technical skills used", example = "[\"Docker\", \"Kubernetes\", \"Terraform\"]")
        List<String> toolsAndSkills
    ) {}

    @Schema(name = "SuggestCareerTargetsRequest", description = "Rank matching target career roles for Step 6 based on interests, priorities, and current resume")
    public record SuggestCareerTargetsRequest(
        @Schema(description = "Current resume content")
        ResumeContent content,

        @Schema(description = "Selected work interests (up to 3)", example = "[\"Working with data\", \"Building technology\", \"Organizing projects\"]")
        @Size(max = 5) List<String> workInterests,

        @Schema(description = "Selected next-opportunity priorities (up to 2)", example = "[\"Learning and growth\", \"Stability\"]")
        @Size(max = 5) List<String> opportunityPriorities,

        @Schema(description = "Max role suggestions to return (default 5)", example = "5")
        @Min(1) @Max(12) Integer limit
    ) {}

    @Schema(name = "GenerateSummariesRequest", description = "Generate 3 tailored 40-80 word Professional Summary options for Step 7")
    public record GenerateSummariesRequest(
        @Schema(description = "Current resume content")
        ResumeContent content,

        @Schema(description = "Target role", example = "DevOps Engineer", maxLength = 150)
        @Size(max = 150) String targetRole,

        @Schema(description = "Experience level label", example = "Entry Level", maxLength = 60)
        @Size(max = 60) String level
    ) {}

    @Schema(name = "ExportResumeRequest", description = "Export parameters (format and optional template override)")
    public record ExportResumeRequest(
        @Schema(description = "Output format: PDF or DOCX", example = "PDF", allowableValues = {"PDF", "DOCX"})
        String format,

        @Schema(description = "Optional template override for this export (defaults to resume's current templateCode)", example = "ATS_MODERN_PROFESSIONAL")
        @Size(max = 50) String templateCode
    ) {}

    @Schema(name = "ExportResumeResponse", description = "Export metadata and direct download URL")
    public record ExportResumeResponse(
        @Schema(description = "Unique export record ID")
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
        @Schema(description = "Relative endpoint path to download the binary file", example = "/api/v1/resumes/0193.../exports/0193.../download")
        String downloadUrl
    ) {}

    // --- Endpoints ---

    @Operation(summary = "List user's saved resumes", description = "Returns active resumes (SCRATCH, UPLOADED, TAILORED) ordered by most recently updated.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Resumes listed.",
            content = @Content(array = @ArraySchema(schema = @Schema(implementation = ResumeSummaryView.class))))
    })
    @GetMapping
    public ResponseEntity<List<ResumeSummaryView>> listResumes(JwtAuthenticationToken auth) {
        return ResponseEntity.ok(service.listResumes(requireOwner(auth)));
    }

    @Operation(
        summary = "Create a new resume from scratch",
        description = "Initializes a structured resume document, optionally prefills contact info from user profile, evaluates initial ATS score, and creates immutable Version #1."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Resume created.",
            headers = @Header(name = "Location", description = "URI of the created resume"),
            content = @Content(schema = @Schema(implementation = ResumeDetailView.class))),
        @ApiResponse(responseCode = "400", description = "Invalid template or input payload.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping
    public ResponseEntity<ResumeDetailView> createResume(
            JwtAuthenticationToken auth,
            @Valid @RequestBody(required = false) CreateResumeRequest request) {
        UUID ownerId = requireOwner(auth);
        CreateResumeRequest req = request != null
            ? request
            : new CreateResumeRequest(null, null, null, Boolean.TRUE, null);
        boolean prefill = req.prefillFromAccount() == null || req.prefillFromAccount();
        ResumeDetailView created = service.createResume(
            ownerId,
            new CreateResumeCommand(req.title(), req.templateCode(), req.targetRole(), prefill, req.content())
        );
        return ResponseEntity.created(URI.create("/api/v1/resumes/" + created.id())).body(created);
    }

    @Operation(summary = "Get resume details & live ATS evaluation", description = "Returns full 8-step JSON content, active template styling tokens, live ATS evaluation, and Quick Tailor change log.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Resume fetched.",
            content = @Content(schema = @Schema(implementation = ResumeDetailView.class))),
        @ApiResponse(responseCode = "404", description = "Resume not found.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/{id}")
    public ResponseEntity<ResumeDetailView> getResume(
            JwtAuthenticationToken auth,
            @PathVariable UUID id) {
        return ResponseEntity.ok(service.getResume(requireOwner(auth), id));
    }

    @Operation(summary = "Save or update resume draft", description = "Saves step changes, switches template if changed, recalculates live ATS score, and appends an immutable version snapshot when content changes.")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Resume updated.",
            content = @Content(schema = @Schema(implementation = ResumeDetailView.class)))
    })
    @PutMapping("/{id}")
    public ResponseEntity<ResumeDetailView> updateResume(
            JwtAuthenticationToken auth,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateResumeRequest req) {
        return saveUpdate(auth, id, req);
    }

    @Operation(summary = "Partially update resume draft or template", description = "Alias for partial updates such as switching templates, renaming title, or updating a subset of fields.")
    @PatchMapping("/{id}")
    public ResponseEntity<ResumeDetailView> patchResume(
            JwtAuthenticationToken auth,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateResumeRequest req) {
        return saveUpdate(auth, id, req);
    }

    private ResponseEntity<ResumeDetailView> saveUpdate(
            JwtAuthenticationToken auth, UUID id, UpdateResumeRequest req) {
        UUID ownerId = requireOwner(auth);
        boolean snapshot = Boolean.TRUE.equals(req.createVersionSnapshot());
        ResumeDetailView updated = service.updateResume(
            ownerId,
            id,
            new UpdateResumeCommand(
                req.title(),
                req.templateCode(),
                req.status(),
                req.targetRole(),
                req.targetJobDescription(),
                req.targetJobUrl(),
                req.content(),
                snapshot,
                req.versionReason()
            )
        );
        return ResponseEntity.ok(updated);
    }

    @Operation(summary = "Duplicate a resume", description = "Creates a new editable DRAFT copy of an existing resume and its current content.")
    @PostMapping("/{id}/duplicate")
    public ResponseEntity<ResumeDetailView> duplicateResume(
            JwtAuthenticationToken auth,
            @PathVariable UUID id) {
        ResumeDetailView copy = service.duplicateResume(requireOwner(auth), id);
        return ResponseEntity.created(URI.create("/api/v1/resumes/" + copy.id())).body(copy);
    }

    @Operation(summary = "Delete a resume", description = "Soft-deletes the resume from the user's active workspace.")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteResume(
            JwtAuthenticationToken auth,
            @PathVariable UUID id) {
        service.deleteResume(requireOwner(auth), id);
        return ResponseEntity.noContent().build();
    }

    @Operation(summary = "List immutable version history", description = "Lists all immutable snapshots stored in resume.resume_versions.")
    @GetMapping("/{id}/versions")
    public ResponseEntity<List<ResumeVersionView>> listVersions(
            JwtAuthenticationToken auth,
            @PathVariable UUID id) {
        return ResponseEntity.ok(service.listVersions(requireOwner(auth), id));
    }

    @Operation(summary = "Restore an earlier immutable version", description = "Restores content from an earlier version into a new immutable head version without mutating history.")
    @PostMapping("/{id}/versions/{versionId}/restore")
    public ResponseEntity<ResumeDetailView> restoreVersion(
            JwtAuthenticationToken auth,
            @PathVariable UUID id,
            @PathVariable UUID versionId) {
        return ResponseEntity.ok(service.restoreVersion(requireOwner(auth), id, versionId));
    }

    // --- Live ATS Scoring ---

    @Operation(summary = "Recompute live ATS score for saved resume")
    @PostMapping("/{id}/score")
    public ResponseEntity<ScoreEvaluationView> scoreResume(
            JwtAuthenticationToken auth,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) PreviewScoreRequest req) {
        UUID ownerId = requireOwner(auth);
        String role = req != null ? req.targetRole() : null;
        String jd = req != null ? req.jobDescription() : null;
        return ResponseEntity.ok(service.scoreResume(ownerId, id, role, jd));
    }

    @Operation(summary = "Stateless Live Preview ATS score calculation", description = "Evaluates current unsaved editor content in real time to drive the Live Preview ATS badge (e.g., 72 -> 85).")
    @PostMapping("/preview-score")
    public ResponseEntity<ScoreEvaluationView> previewScore(
            JwtAuthenticationToken auth,
            @Valid @RequestBody PreviewScoreRequest req) {
        requireOwner(auth);
        return ResponseEntity.ok(service.previewScore(req.content(), req.targetRole(), req.jobDescription()));
    }

    // --- Import & Quick Tailor ---

    @Operation(
        summary = "Import an uploaded PDF/DOCX/image resume into the Resume Builder",
        description = "Parses text via PDFBox -> Tika -> Tesseract OCR and structures contact, summary, experience, education, skills, projects, and certifications into an editable resume."
    )
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ResumeDetailView> importMultipart(
            JwtAuthenticationToken auth,
            @Parameter(description = "Resume file (PDF, DOCX, DOC, ODT, RTF, PNG, JPEG, TIFF)")
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "fileId", required = false) UUID fileId,
            @RequestParam(value = "templateCode", required = false) String templateCode,
            @RequestParam(value = "title", required = false) String title) {
        UUID ownerId = requireOwner(auth);
        ValidatedUpload upload = validateOptionalFile(file, fileId == null);
        ResumeDetailView imported = service.importFromUpload(
            ownerId,
            fileId,
            upload != null ? upload.bytes() : null,
            upload != null ? upload.mimeType() : null,
            upload != null ? upload.fileName() : null,
            templateCode,
            title
        );
        return ResponseEntity.created(URI.create("/api/v1/resumes/" + imported.id())).body(imported);
    }

    @Operation(
        summary = "Quick Tailor (Multipart Upload + Job Description)",
        description = "Accepts an uploaded file (or existing fileId / sourceResumeId) plus a job description. Evaluates baseline ATS score (scoreBefore), applies truth-preserving JD tailoring (plus LLM enhancement for subscribed premium users), saves a new TAILORED resume leaving the original untouched, and returns scoreAfter + transparent change log."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Tailored resume created and scored.",
            content = @Content(schema = @Schema(implementation = QuickTailorView.class))),
        @ApiResponse(responseCode = "400", description = "Missing file/resume or empty job description.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    @PostMapping(value = "/quick-tailor", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<QuickTailorView> quickTailorMultipart(
            JwtAuthenticationToken auth,
            @RequestPart(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "fileId", required = false) UUID fileId,
            @RequestParam(value = "sourceResumeId", required = false) UUID sourceResumeId,
            @RequestParam("jobDescription") String jobDescription,
            @RequestParam(value = "targetRole", required = false) String targetRole,
            @RequestParam(value = "jobPostingUrl", required = false) String jobPostingUrl,
            @RequestParam(value = "templateCode", required = false) String templateCode,
            @RequestParam(value = "title", required = false) String title) {
        UUID ownerId = requireOwner(auth);
        boolean requireFileBytes = (fileId == null && sourceResumeId == null);
        ValidatedUpload upload = validateOptionalFile(file, requireFileBytes);

        QuickTailorView tailored = service.quickTailor(
            ownerId,
            new QuickTailorCommand(
                sourceResumeId,
                fileId,
                upload != null ? upload.bytes() : null,
                upload != null ? upload.mimeType() : null,
                upload != null ? upload.fileName() : null,
                targetRole,
                jobDescription,
                jobPostingUrl,
                templateCode,
                title
            )
        );
        return ResponseEntity.created(URI.create("/api/v1/resumes/" + tailored.resume().id())).body(tailored);
    }

    @Operation(
        summary = "Quick Tailor (JSON via fileId or sourceResumeId)",
        description = "JSON alternative to multipart /quick-tailor when tailoring an already-uploaded fileId or saved workspace resume."
    )
    @PostMapping("/quick-tailor/json")
    public ResponseEntity<QuickTailorView> quickTailorJson(
            JwtAuthenticationToken auth,
            @Valid @RequestBody QuickTailorJsonRequest req) {
        UUID ownerId = requireOwner(auth);
        QuickTailorView tailored = service.quickTailor(
            ownerId,
            new QuickTailorCommand(
                req.sourceResumeId(),
                req.fileId(),
                null,
                null,
                null,
                req.targetRole(),
                req.jobDescription(),
                req.jobPostingUrl(),
                req.templateCode(),
                req.title()
            )
        );
        return ResponseEntity.created(URI.create("/api/v1/resumes/" + tailored.resume().id())).body(tailored);
    }

    // --- Interactive Guided Builder Assistants ---

    @Operation(summary = "Improve Experience or Education bullets ('Improve with AI')", description = "Upgrades passive bullets with high-impact action verbs and outcome clarity; uses LLM on active paid tiers when AI is enabled.")
    @PostMapping("/assist/improve-bullets")
    public ResponseEntity<BulletImprovementView> improveBullets(
            JwtAuthenticationToken auth,
            @Valid @RequestBody ImproveBulletsRequest req) {
        return ResponseEntity.ok(service.improveBullets(requireOwner(auth), req.bullets(), req.contextTitle(), req.targetRole()));
    }

    @Operation(summary = "Suggest missing Core and Professional skills ('Suggest missing skills')", description = "Suggests role-aligned skills grounded in target role and resume context without duplicating existing skills.")
    @PostMapping("/assist/suggest-skills")
    public ResponseEntity<SkillSuggestions> suggestSkills(
            JwtAuthenticationToken auth,
            @Valid @RequestBody SuggestSkillsRequest req) {
        requireOwner(auth);
        int limit = req.limit() != null ? req.limit() : 6;
        return ResponseEntity.ok(service.suggestSkills(req.content(), req.targetRole(), limit));
    }

    @Operation(summary = "Structure raw project notes into resume-ready project block (Step 5 Project Finder)", description = "Converts informal descriptions ('whatDidYouDo', 'result', 'toolsAndSkills') into a polished project title, summary, ATS bullets, and identified skills.")
    @PostMapping("/assist/structure-project")
    public ResponseEntity<StructuredProjectOutput> structureProject(
            JwtAuthenticationToken auth,
            @Valid @RequestBody StructureProjectRequest req) {
        requireOwner(auth);
        return ResponseEntity.ok(service.structureProject(
            req.projectName(), req.projectType(), req.role(), req.whatDidYouDo(), req.result(), req.toolsAndSkills()
        ));
    }

    @Operation(summary = "Show tailored career role suggestions (Step 6 Career Target)", description = "Ranks matching roles from the 24-role catalog combining work interests, opportunity priorities, and resume skill evidence.")
    @PostMapping("/assist/career-targets")
    public ResponseEntity<List<CareerRoleSuggestion>> suggestCareerTargets(
            JwtAuthenticationToken auth,
            @Valid @RequestBody SuggestCareerTargetsRequest req) {
        requireOwner(auth);
        int limit = req.limit() != null ? req.limit() : 5;
        return ResponseEntity.ok(service.suggestCareerTargets(
            req.content(), req.workInterests(), req.opportunityPriorities(), limit
        ));
    }

    @Operation(summary = "Generate 3 tailored Professional Summary versions (Step 7 'Generate with AI')", description = "Generates Results-Driven, Technical Specialist, and Concise ATS summaries (40-80 words) grounded in candidate facts.")
    @PostMapping("/assist/generate-summaries")
    public ResponseEntity<SummaryGenerationView> generateSummaries(
            JwtAuthenticationToken auth,
            @Valid @RequestBody GenerateSummariesRequest req) {
        return ResponseEntity.ok(service.generateSummaries(
            requireOwner(auth), req.content(), req.targetRole(), req.level()
        ));
    }

    // --- PDF & DOCX Exports ---

    @Operation(
        summary = "Render and persist a PDF or DOCX resume export",
        description = "Generates and caches an ATS-safe PDF (PDFBox) or editable Word DOCX (Apache POI) for the active resume version and chosen template."
    )
    @PostMapping("/{id}/export")
    public ResponseEntity<ExportResumeResponse> createExport(
            JwtAuthenticationToken auth,
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ExportResumeRequest req) {
        UUID ownerId = requireOwner(auth);
        String format = req != null ? req.format() : "PDF";
        String templateOverride = req != null ? req.templateCode() : null;
        ExportArtifactView out = service.exportResume(ownerId, id, format, templateOverride);
        return ResponseEntity.ok(new ExportResumeResponse(
            out.exportId(),
            out.resumeId(),
            out.versionId(),
            out.templateCode(),
            out.format(),
            out.fileName(),
            out.mimeType(),
            out.fileSize(),
            out.sha256(),
            out.status(),
            out.downloadUrl()
        ));
    }

    @Operation(
        summary = "Direct download resume as PDF or DOCX",
        description = "One-click download endpoint returning application/pdf or DOCX attachment headers matching the active (or overridden) template."
    )
    @GetMapping("/{id}/download")
    public ResponseEntity<byte[]> downloadDirect(
            JwtAuthenticationToken auth,
            @PathVariable UUID id,
            @RequestParam(value = "format", defaultValue = "PDF") String format,
            @RequestParam(value = "templateCode", required = false) String templateCode) {
        ExportArtifactView out = service.exportResume(requireOwner(auth), id, format, templateCode);
        return binaryAttachmentResponse(out);
    }

    @Operation(summary = "List previous exports for a resume")
    @GetMapping("/{id}/exports")
    public ResponseEntity<List<ExportMetadataView>> listExports(
            JwtAuthenticationToken auth,
            @PathVariable UUID id) {
        return ResponseEntity.ok(service.listExports(requireOwner(auth), id));
    }

    @Operation(summary = "Download a generated export by ID")
    @GetMapping("/{id}/exports/{exportId}/download")
    public ResponseEntity<byte[]> downloadById(
            JwtAuthenticationToken auth,
            @PathVariable UUID id,
            @PathVariable UUID exportId) {
        ExportArtifactView out = service.downloadExport(requireOwner(auth), id, exportId);
        return binaryAttachmentResponse(out);
    }

    // --- Helpers ---

    private static ResponseEntity<byte[]> binaryAttachmentResponse(ExportArtifactView out) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.parseMediaType(out.mimeType()));
        headers.setContentLength(out.fileSize());
        headers.setContentDisposition(
            ContentDisposition.attachment().filename(out.fileName()).build()
        );
        return ResponseEntity.ok().headers(headers).body(out.contentBytes());
    }

    private static ValidatedUpload validateOptionalFile(MultipartFile file, boolean required) {
        if (file == null || file.isEmpty()) {
            if (required) {
                throw DomainException.invalid("Upload a non-empty resume file.");
            }
            return null;
        }
        if (file.getSize() > DocumentParserService.MAX_FILE_SIZE_BYTES) {
            throw DomainException.invalid("File size exceeds 10 MB limit.");
        }
        String fileName = file.getOriginalFilename() != null ? file.getOriginalFilename() : "resume";
        String resolvedMime = DocumentParserService.normalizeMimeType(file.getContentType(), fileName);
        if (!DocumentParserService.isSupportedMimeType(resolvedMime)) {
            throw DomainException.invalid(
                "Unsupported file type: " + file.getContentType()
                    + ". Accepted: PDF, DOCX, DOC, ODT, RTF, PNG, JPEG, TIFF."
            );
        }
        try {
            return new ValidatedUpload(file.getBytes(), resolvedMime, fileName);
        } catch (IOException e) {
            throw new DomainException(ErrorCode.ANALYSIS_FAILED, "Could not read uploaded file bytes.");
        }
    }

    private static UUID requireOwner(JwtAuthenticationToken token) {
        if (token == null) {
            throw new DomainException(ErrorCode.UNAUTHENTICATED, "Authentication required.");
        }
        return UUID.fromString(token.getName());
    }

    private record ValidatedUpload(byte[] bytes, String mimeType, String fileName) {}
}
