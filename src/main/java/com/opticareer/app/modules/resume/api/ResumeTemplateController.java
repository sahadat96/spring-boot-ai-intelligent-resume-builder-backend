package com.opticareer.app.modules.resume.api;

import com.opticareer.app.modules.resume.application.ResumeBuilderService;
import com.opticareer.app.modules.resume.application.ResumeBuilderService.TemplateView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@Tag(
    name = "Resume Templates",
    description = """
        Public curated ATS-compatible resume templates owned by the backend.
        Returns full layout/design tokens (`layoutConfig`) for dynamic frontend Live Preview styling
        plus live SVG thumbnails (`/api/v1/resume-templates/{code}/preview.svg`) synchronized 1-to-1 with PDF/DOCX exports.
        """)
@RestController
@RequestMapping("/api/v1/resume-templates")
public class ResumeTemplateController {

    private final ResumeBuilderService service;

    public ResumeTemplateController(ResumeBuilderService service) {
        this.service = service;
    }

    @Operation(
        summary = "List all curated ATS resume templates",
        description = "Returns all 6 active resume templates with styling tokens (fonts, accent hex colors, divider geometry, section order) and SVG preview URLs."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Templates listed.",
            content = @Content(array = @ArraySchema(schema = @Schema(implementation = TemplateView.class))))
    })
    @GetMapping
    public ResponseEntity<List<TemplateView>> listTemplates() {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.maxAge(10, TimeUnit.MINUTES).cachePublic())
            .body(service.listTemplates());
    }

    @Operation(
        summary = "Get single resume template specification",
        description = "Returns full metadata and Live Preview design tokens for a given template code or display name (e.g. MINIMAL_ATS, MODERN_PROFESSIONAL)."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Template returned.",
            content = @Content(schema = @Schema(implementation = TemplateView.class))),
        @ApiResponse(responseCode = "400", description = "Unknown template code.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/{code}")
    public ResponseEntity<TemplateView> getTemplate(
            @Parameter(description = "Template code (e.g. ATS_MODERN_PROFESSIONAL, MINIMAL_ATS, MODERN_PROFESSIONAL, EXECUTIVE_LUXURY, SILICON_VALLEY, CREATIVE_PROFESSIONAL)")
            @PathVariable String code) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.maxAge(10, TimeUnit.MINUTES).cachePublic())
            .body(service.getTemplate(code));
    }

    @Operation(
        summary = "Render template card preview SVG thumbnail",
        description = "Generates a crisp miniature vector preview reflecting the exact layout, typography hierarchy, and accent palette of the requested template."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "SVG thumbnail rendered.",
            content = @Content(mediaType = "image/svg+xml"))
    })
    @GetMapping(value = "/{code}/preview.svg", produces = "image/svg+xml")
    public ResponseEntity<String> previewSvg(@PathVariable String code) {
        return ResponseEntity.ok()
            .contentType(MediaType.valueOf("image/svg+xml"))
            .cacheControl(CacheControl.maxAge(1, TimeUnit.HOURS).cachePublic())
            .body(service.renderTemplatePreviewSvg(code));
    }
}
