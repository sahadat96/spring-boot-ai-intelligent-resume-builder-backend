package com.opticareer.app.modules.skillgap.api;

import com.opticareer.app.modules.skillgap.application.SkillGapService;
import com.opticareer.app.modules.skillgap.domain.SkillGapMatrixEngine.SkillGapAnalysisReport;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.UUID;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@Tag(
    name = "Skill Gap",
    description = "Skill Gap & Impact Matrix: ATS score, Priority Actions, Learning Roadmap, Strengths, Key Issues, Weaknesses, and Projected Impact.")
@RestController
@RequestMapping("/api/v1/skill-gap")
public class SkillGapController {

    private final SkillGapService service;

    public SkillGapController(SkillGapService service) {
        this.service = service;
    }

    @Operation(summary = "Get Skill Gap & Impact Matrix analysis for the authenticated user")
    @GetMapping({"", "/analysis"})
    public SkillGapAnalysisReport getSkillGap(
            @RequestParam(required = false) String role,
            JwtAuthenticationToken auth) {
        return service.getSkillGap(UUID.fromString(auth.getName()), role);
    }
}
