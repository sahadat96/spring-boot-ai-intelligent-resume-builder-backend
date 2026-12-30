package com.opticareer.app.modules.coverletter.api;

import com.opticareer.app.modules.coverletter.application.CoverLetterService;
import com.opticareer.app.modules.coverletter.application.CoverLetterService.*;
import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
import com.opticareer.app.modules.coverletter.domain.CoverLetterGeneratorEngine.CoverLetterScoreResult;
import com.opticareer.app.shared.error.DomainException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.io.IOException;
import java.net.URI;
import java.util.List;
import java.util.UUID;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@Tag(
    name = "Cover Letter Builder",
    description = """
        End-to-end Cover Letter Builder, AI/Resume-Grounded Generation, Old Cover Letter Import & Rewrite,
        Live ATS Scoring, Version History, and 1-to-1 PDF & DOCX Export endpoints.

        **Supported Integration Workflows:**
        1. **Templates:** Load `GET /api/v1/cover-letter-templates` (public) for the 5 curated templates, live preview style tokens, and card SVG thumbnails.
        2. **Create New Letter (Scratch or Resume + JD):** Call `POST /api/v1/cover-letters/generate` (`multipart/form-data`) or `/generate/json` with optional resume file / `sourceResumeId` and `jobDescription`, `jobLink`, `companyDetails`, `templateCode`. Or call `POST /api/v1/cover-letters` for a blank/prefilled draft.
        3. **Import / Improve Old Letter:** Call `POST /api/v1/cover-letters/improve` (`multipart/form-data`) or `/improve/json` with an uploaded old cover letter (PDF/DOCX/TXT) or text + target JD to parse, score before/after, and rewrite. Or call `POST /api/v1/cover-letters/import` to parse into editable fields without rewriting.
        4. **Live Editor & Scoring:** Save edits via `PUT /api/v1/cover-letters/{id}`, generate/regenerate body via `POST /api/v1/cover-letters/assist/generate-body`, and evaluate real-time ATS score via `POST /api/v1/cover-letters/preview-score`.
        5. **Download PDF / DOCX:** Call `GET /api/v1/cover-letters/{id}/download?format=PDF|DOCX` or `POST /api/v1/cover-letters/{id}/export`.
        """)
@RestController
@RequestMapping("/api/v1/cover-letters")
public class CoverLetterController {

    private final CoverLetterService service;

    public CoverLetterController(CoverLetterService service) {
        this.service = service;
    }

    // --- Request DTOs ---

    public record CreateCoverLetterRequest(
        @Size(max = 150) String title,
        @Size(max = 50) String templateCode,
        @Size(max = 150) String targetRole,
        @Size(max = 15000) String jobDescription,
        @Size(max = 500) String jobLink,
        @Size(max = 2000) String companyDetails,
        @Size(max = 150) String companyName,
        @Size(max = 300) String companyAddress,
        Boolean prefillFromAccount,
        CoverLetterContent content
    ) {}

    public record UpdateCoverLetterRequest(
        @Size(max = 150) String title,
        @Size(max = 50) String templateCode,
        String status,
        @Size(max = 150) String targetRole,
        @Size(max = 15000) String targetJobDescription,
        @Size(max = 500) String targetJobUrl,
        @Size(max = 2000) String companyDetails,
        @Size(max = 150) String companyName,
        @Size(max = 300) String companyAddress,
        CoverLetterContent content,
        Boolean createVersionSnapshot,
        @Size(max = 20) String versionReason
    ) {}

    public record GenerateCoverLetterJsonRequest(
        @Size(max = 150) String title,
        @Size(max = 50) String templateCode,
        @Size(max = 150) String targetRole,
        @Size(max = 15000) String jobDescription,
        @Size(max = 500) String jobLink,
        @Size(max = 2000) String companyDetails,
        @Size(max = 150) String companyName,
        @Size(max = 300) String companyAddress,
        @Size(max = 150) String recipient,
        @Size(max = 30) String tone,
        UUID sourceResumeId,
        UUID resumeFileId
    ) {}

    public record ImportCoverLetterJsonRequest(
        @Size(max = 150) String title,
        @Size(max = 50) String templateCode,
        @Size(max = 150) String targetRole,
        @Size(max = 15000) String jobDescription,
        @Size(max = 500) String jobLink,
        UUID fileId,
        @Size(max = 30000) String rawText
    ) {}

    public record ImproveCoverLetterJsonRequest(
        @Size(max = 150) String title,
        @Size(max = 50) String templateCode,
        @Size(max = 150) String targetRole,
        @Size(max = 15000) String jobDescription,
        @Size(max = 500) String jobLink,
        @Size(max = 2000) String companyDetails,
        @Size(max = 150) String companyName,
        @Size(max = 300) String companyAddress,
        @Size(max = 30) String tone,
        UUID oldLetterFileId,
        @Size(max = 30000) String oldLetterText,
        UUID sourceResumeId,
        UUID resumeFileId
    ) {}

    public record GenerateBodyRequest(
        UUID coverLetterId,
        CoverLetterContent content,
        @Size(max = 150) String targetRole,
        @Size(max = 15000) String jobDescription,
        @Size(max = 150) String companyName,
        @Size(max = 2000) String companyDetails,
        @Size(max = 30) String tone,
        UUID sourceResumeId
    ) {}

    public record PreviewScoreRequest(
        CoverLetterContent content,
        @Size(max = 150) String targetRole,
        @Size(max = 15000) String jobDescription
    ) {}

    public record ExportCoverLetterRequest(
        @Size(max = 8) String format,
        @Size(max = 50) String templateCode
    ) {}

    // --- Endpoints ---

    @Operation(summary = "List all cover letters belonging to the signed-in user")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Cover letters listed.",
            content = @Content(array = @ArraySchema(schema = @Schema(implementation = CoverLetterSummaryView.class))))
    })
    @GetMapping
    public List<CoverLetterSummaryView> listCoverLetters(JwtAuthenticationToken auth) {
        return service.listCoverLetters(ownerId(auth));
    }

    @Operation(summary = "Get full cover letter detail, content, template tokens, and live ATS score")
    @GetMapping("/{id}")
    public CoverLetterDetailView getCoverLetter(@PathVariable UUID id, JwtAuthenticationToken auth) {
        return service.getCoverLetter(ownerId(auth), id);
    }

    @Operation(summary = "Create a new blank or prefilled cover letter draft from scratch (max 10 saved per user)")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Cover letter created."),
        @ApiResponse(responseCode = "409", description = "Maximum of 10 saved cover letters reached.")
    })
    @PostMapping
    public ResponseEntity<CoverLetterDetailView> createCoverLetter(
            @Valid @RequestBody(required = false) CreateCoverLetterRequest req,
            JwtAuthenticationToken auth) {
        CreateCoverLetterRequest safe = req != null
            ? req
            : new CreateCoverLetterRequest(null, null, null, null, null, null, null, null, true, null);
        CoverLetterDetailView created = service.createCoverLetter(
            ownerId(auth),
            new CreateCoverLetterCommand(
                safe.title(), safe.templateCode(), safe.targetRole(),
                safe.jobDescription(), safe.jobLink(), safe.companyDetails(),
                safe.prefillFromAccount(), safe.content(),
                safe.companyName(), safe.companyAddress()
            )
        );
        return ResponseEntity.created(URI.create("/api/v1/cover-letters/" + created.id())).body(created);
    }

    @Operation(summary = "Save edits across any input field in the Cover Letter Live Preview editor (allowed at 10/10)")
    @PutMapping("/{id}")
    public CoverLetterDetailView updateCoverLetter(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateCoverLetterRequest req,
            JwtAuthenticationToken auth) {
        return service.updateCoverLetter(
            ownerId(auth),
            id,
            new UpdateCoverLetterCommand(
                req.title(), req.templateCode(), req.status(),
                req.targetRole(), req.targetJobDescription(), req.targetJobUrl(),
                req.content(), req.createVersionSnapshot(), req.versionReason(),
                req.companyName(), req.companyAddress(), req.companyDetails()
            )
        );
    }

    @Operation(summary = "Soft-delete a cover letter")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteCoverLetter(@PathVariable UUID id, JwtAuthenticationToken auth) {
        service.deleteCoverLetter(ownerId(auth), id);
        return ResponseEntity.noContent().build();
    }

    @Operation(
        summary = "Create new cover letter from optional uploaded resume + job description (multipart)",
        description = "Powers the 'Create new letter' tab in Figma: accepts optional resume file (PDF/DOCX/TXT) or sourceResumeId, jobDescription, jobLink, companyName, companyAddress, companyDetails, and templateCode. Max 10 saved cover letters per user.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Cover letter generated."),
        @ApiResponse(responseCode = "409", description = "Maximum of 10 saved cover letters reached.")
    })
    @PostMapping(value = "/generate", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<GenerateCoverLetterView> generateMultipart(
            @RequestPart(value = "resume", required = false) MultipartFile resumeFile,
            @RequestParam(value = "sourceResumeId", required = false) UUID sourceResumeId,
            @RequestParam(value = "resumeFileId", required = false) UUID resumeFileId,
            @RequestParam(value = "jobDescription", required = false) String jobDescription,
            @RequestParam(value = "targetRole", required = false) String targetRole,
            @RequestParam(value = "jobLink", required = false) String jobLink,
            @RequestParam(value = "companyDetails", required = false) String companyDetails,
            @RequestParam(value = "companyName", required = false) String companyName,
            @RequestParam(value = "companyAddress", required = false) String companyAddress,
            @RequestParam(value = "recipient", required = false) String recipient,
            @RequestParam(value = "templateCode", required = false) String templateCode,
            @RequestParam(value = "tone", required = false) String tone,
            @RequestParam(value = "title", required = false) String title,
            JwtAuthenticationToken auth) {
        byte[] bytes = extractBytes(resumeFile);
        GenerateCoverLetterView view = service.generateFromScratchOrResume(
            ownerId(auth),
            new GenerateCoverLetterCommand(
                title, templateCode, targetRole, jobDescription, jobLink,
                companyDetails, companyName, companyAddress, recipient, tone,
                sourceResumeId, resumeFileId,
                bytes,
                resumeFile != null ? resumeFile.getContentType() : null,
                resumeFile != null ? resumeFile.getOriginalFilename() : null
            )
        );
        return ResponseEntity.created(URI.create("/api/v1/cover-letters/" + view.coverLetter().id())).body(view);
    }

    @Operation(summary = "Create new cover letter from existing resumeId/fileId + job description (JSON, max 10 saved per user)")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Cover letter generated."),
        @ApiResponse(responseCode = "409", description = "Maximum of 10 saved cover letters reached.")
    })
    @PostMapping(value = "/generate/json", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<GenerateCoverLetterView> generateJson(
            @Valid @RequestBody GenerateCoverLetterJsonRequest req,
            JwtAuthenticationToken auth) {
        GenerateCoverLetterView view = service.generateFromScratchOrResume(
            ownerId(auth),
            new GenerateCoverLetterCommand(
                req.title(), req.templateCode(), req.targetRole(), req.jobDescription(), req.jobLink(),
                req.companyDetails(), req.companyName(), req.companyAddress(), req.recipient(), req.tone(),
                req.sourceResumeId(), req.resumeFileId(), null, null, null
            )
        );
        return ResponseEntity.created(URI.create("/api/v1/cover-letters/" + view.coverLetter().id())).body(view);
    }

    @Operation(
        summary = "Import an existing cover letter file (PDF/DOCX/TXT) into editable structured fields",
        description = "Parses an uploaded old cover letter into structured fields without rewriting. Max 10 saved cover letters per user.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Cover letter imported."),
        @ApiResponse(responseCode = "409", description = "Maximum of 10 saved cover letters reached.")
    })
    @PostMapping(value = "/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<CoverLetterDetailView> importMultipart(
            @RequestPart("file") MultipartFile file,
            @RequestParam(value = "templateCode", required = false) String templateCode,
            @RequestParam(value = "targetRole", required = false) String targetRole,
            @RequestParam(value = "jobDescription", required = false) String jobDescription,
            @RequestParam(value = "jobLink", required = false) String jobLink,
            @RequestParam(value = "title", required = false) String title,
            JwtAuthenticationToken auth) {
        byte[] bytes = extractBytes(file);
        CoverLetterDetailView created = service.importOldLetter(
            ownerId(auth),
            new ImportCoverLetterCommand(
                title, templateCode, targetRole, jobDescription, jobLink,
                null, bytes, file != null ? file.getContentType() : null,
                file != null ? file.getOriginalFilename() : null, null
            )
        );
        return ResponseEntity.created(URI.create("/api/v1/cover-letters/" + created.id())).body(created);
    }

    @Operation(summary = "Import an existing cover letter from fileId or raw text (JSON)")
    @PostMapping(value = "/import/json", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<CoverLetterDetailView> importJson(
            @Valid @RequestBody ImportCoverLetterJsonRequest req,
            JwtAuthenticationToken auth) {
        CoverLetterDetailView created = service.importOldLetter(
            ownerId(auth),
            new ImportCoverLetterCommand(
                req.title(), req.templateCode(), req.targetRole(), req.jobDescription(), req.jobLink(),
                req.fileId(), null, null, null, req.rawText()
            )
        );
        return ResponseEntity.created(URI.create("/api/v1/cover-letters/" + created.id())).body(created);
    }

    @Operation(
        summary = "Improve an old cover letter (multipart upload + target job description)",
        description = "Powers the 'Improve old letter' tab in Figma: parses uploaded old cover letter (PDF/DOCX/TXT), optionally enriches with resume, computes scoreBefore/scoreAfter, and rewrites tone, structure & relevance. Max 10 saved cover letters per user.")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Improved cover letter created."),
        @ApiResponse(responseCode = "409", description = "Maximum of 10 saved cover letters reached.")
    })
    @PostMapping(value = "/improve", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImproveCoverLetterView> improveMultipart(
            @RequestPart(value = "file", required = false) MultipartFile oldLetterFile,
            @RequestPart(value = "resume", required = false) MultipartFile resumeFile,
            @RequestParam(value = "oldLetterFileId", required = false) UUID oldLetterFileId,
            @RequestParam(value = "oldLetterText", required = false) String oldLetterText,
            @RequestParam(value = "sourceResumeId", required = false) UUID sourceResumeId,
            @RequestParam(value = "resumeFileId", required = false) UUID resumeFileId,
            @RequestParam(value = "jobDescription", required = false) String jobDescription,
            @RequestParam(value = "targetRole", required = false) String targetRole,
            @RequestParam(value = "jobLink", required = false) String jobLink,
            @RequestParam(value = "companyDetails", required = false) String companyDetails,
            @RequestParam(value = "companyName", required = false) String companyName,
            @RequestParam(value = "companyAddress", required = false) String companyAddress,
            @RequestParam(value = "templateCode", required = false) String templateCode,
            @RequestParam(value = "tone", required = false) String tone,
            @RequestParam(value = "title", required = false) String title,
            JwtAuthenticationToken auth) {
        byte[] oldBytes = extractBytes(oldLetterFile);
        byte[] resBytes = extractBytes(resumeFile);
        ImproveCoverLetterView view = service.improveOldLetter(
            ownerId(auth),
            new ImproveCoverLetterCommand(
                title, templateCode, targetRole, jobDescription, jobLink,
                companyDetails, companyName, companyAddress, tone,
                oldLetterFileId, oldBytes,
                oldLetterFile != null ? oldLetterFile.getContentType() : null,
                oldLetterFile != null ? oldLetterFile.getOriginalFilename() : null,
                oldLetterText,
                sourceResumeId, resumeFileId, resBytes,
                resumeFile != null ? resumeFile.getContentType() : null,
                resumeFile != null ? resumeFile.getOriginalFilename() : null
            )
        );
        return ResponseEntity.created(URI.create("/api/v1/cover-letters/" + view.coverLetter().id())).body(view);
    }

    @Operation(summary = "Improve an old cover letter from fileId or raw text (JSON, max 10 saved per user)")
    @ApiResponses({
        @ApiResponse(responseCode = "201", description = "Improved cover letter created."),
        @ApiResponse(responseCode = "409", description = "Maximum of 10 saved cover letters reached.")
    })
    @PostMapping(value = "/improve/json", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<ImproveCoverLetterView> improveJson(
            @Valid @RequestBody ImproveCoverLetterJsonRequest req,
            JwtAuthenticationToken auth) {
        ImproveCoverLetterView view = service.improveOldLetter(
            ownerId(auth),
            new ImproveCoverLetterCommand(
                req.title(), req.templateCode(), req.targetRole(), req.jobDescription(), req.jobLink(),
                req.companyDetails(), req.companyName(), req.companyAddress(), req.tone(),
                req.oldLetterFileId(), null, null, null, req.oldLetterText(),
                req.sourceResumeId(), req.resumeFileId(), null, null, null
            )
        );
        return ResponseEntity.created(URI.create("/api/v1/cover-letters/" + view.coverLetter().id())).body(view);
    }

    @Operation(summary = "Generate or regenerate cover letter body ('Generate with AI' button in editor)")
    @PostMapping("/assist/generate-body")
    public GenerateBodyResult generateBody(
            @Valid @RequestBody GenerateBodyRequest req,
            JwtAuthenticationToken auth) {
        return service.generateBodyAssist(
            ownerId(auth),
            new GenerateBodyCommand(
                req.coverLetterId(), req.content(), req.targetRole(), req.jobDescription(),
                req.companyName(), req.companyDetails(), req.tone(), req.sourceResumeId()
            )
        );
    }

    @Operation(summary = "Evaluate deterministic Live Preview ATS score on unsaved editor content")
    @PostMapping("/preview-score")
    public CoverLetterScoreResult previewScore(@Valid @RequestBody PreviewScoreRequest req) {
        return service.previewScore(req.content(), req.targetRole(), req.jobDescription());
    }

    @Operation(summary = "Persist and prepare a PDF or DOCX export for a cover letter")
    @PostMapping("/{id}/export")
    public ExportedFileView exportCoverLetter(
            @PathVariable UUID id,
            @Valid @RequestBody(required = false) ExportCoverLetterRequest req,
            JwtAuthenticationToken auth) {
        String format = req != null ? req.format() : "PDF";
        String templateCode = req != null ? req.templateCode() : null;
        return service.exportCoverLetter(ownerId(auth), id, format, templateCode);
    }

    @Operation(summary = "Download cover letter directly as PDF or DOCX matching the active template")
    @GetMapping("/{id}/download")
    public ResponseEntity<byte[]> downloadDirect(
            @PathVariable UUID id,
            @Parameter(description = "PDF or DOCX", example = "PDF")
            @RequestParam(defaultValue = "PDF") String format,
            @Parameter(description = "Optional template override")
            @RequestParam(required = false) String templateCode,
            JwtAuthenticationToken auth) {
        ExportedFileView exported = service.exportCoverLetter(ownerId(auth), id, format, templateCode);
        ExportedFilePayload payload = service.downloadExport(ownerId(auth), id, exported.exportId());
        return binaryResponse(payload);
    }

    @Operation(summary = "Download a previously generated cover letter export by exportId")
    @GetMapping("/{id}/exports/{exportId}/download")
    public ResponseEntity<byte[]> downloadExport(
            @PathVariable UUID id,
            @PathVariable UUID exportId,
            JwtAuthenticationToken auth) {
        ExportedFilePayload payload = service.downloadExport(ownerId(auth), id, exportId);
        return binaryResponse(payload);
    }

    private static ResponseEntity<byte[]> binaryResponse(ExportedFilePayload payload) {
        ContentDisposition disposition = ContentDisposition.attachment()
            .filename(payload.fileName())
            .build();
        return ResponseEntity.ok()
            .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
            .contentType(MediaType.parseMediaType(payload.mimeType()))
            .contentLength(payload.bytes().length)
            .body(payload.bytes());
    }

    private static byte[] extractBytes(MultipartFile file) {
        if (file == null || file.isEmpty()) return null;
        try {
            return file.getBytes();
        } catch (IOException e) {
            throw DomainException.invalid("Failed reading uploaded file: " + e.getMessage());
        }
    }

    private static UUID ownerId(JwtAuthenticationToken auth) {
        return UUID.fromString(auth.getName());
    }
}
