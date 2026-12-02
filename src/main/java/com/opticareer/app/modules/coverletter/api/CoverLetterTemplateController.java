package com.opticareer.app.modules.coverletter.api;

import com.opticareer.app.modules.coverletter.application.CoverLetterService;
import com.opticareer.app.modules.coverletter.application.CoverLetterService.TemplateView;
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
    name = "Cover Letter Templates",
    description = """
        Public curated ATS-compatible Cover Letter templates owned by the backend (5 designs).
        Returns full layout/design tokens (`layoutConfig`) for dynamic frontend Live Preview styling
        plus live SVG thumbnails (`/api/v1/cover-letter-templates/{code}/preview.svg`) synchronized 1-to-1 with PDF/DOCX exports.
        """)
@RestController
@RequestMapping("/api/v1/cover-letter-templates")
public class CoverLetterTemplateController {

    private final CoverLetterService service;

    public CoverLetterTemplateController(CoverLetterService service) {
        this.service = service;
    }

    @Operation(summary = "List all 5 curated ATS cover letter templates")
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

    @Operation(summary = "Get single cover letter template specification")
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Template returned.",
            content = @Content(schema = @Schema(implementation = TemplateView.class))),
        @ApiResponse(responseCode = "400", description = "Unknown template code.",
            content = @Content(schema = @Schema(implementation = ProblemDetail.class)))
    })
    @GetMapping("/{code}")
    public ResponseEntity<TemplateView> getTemplate(
            @Parameter(description = "Template code (e.g. MODERN_PROFESSIONAL, ATS_CLASSIC, MINIMAL_CLEAN, EXECUTIVE_LUXURY, CREATIVE_PROFESSIONAL)")
            @PathVariable String code) {
        return ResponseEntity.ok()
            .cacheControl(CacheControl.maxAge(10, TimeUnit.MINUTES).cachePublic())
            .body(service.getTemplate(code));
    }

    @Operation(summary = "Render cover letter template card preview SVG thumbnail")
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
