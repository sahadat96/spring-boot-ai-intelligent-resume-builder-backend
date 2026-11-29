package com.opticareer.app.modules.resume;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.opticareer.app.modules.account.AccountApi;
import com.opticareer.app.modules.analysis.AnalysisApi;
import com.opticareer.app.modules.analysis.AnalysisApi.UploadedFileData;
import com.opticareer.app.modules.analysis.parsing.DocumentParserService;
import com.opticareer.app.modules.analysis.scoring.AtsScoreCalculator;
import com.opticareer.app.modules.analysis.scoring.ContentScoreCalculator;
import com.opticareer.app.modules.analysis.scoring.FormattingScoreCalculator;
import com.opticareer.app.modules.analysis.scoring.ResumeScoreEngine;
import com.opticareer.app.modules.identity.IdentityApi;
import com.opticareer.app.modules.resume.api.ResumeBuilderController;
import com.opticareer.app.modules.resume.api.ResumeTemplateController;
import com.opticareer.app.modules.resume.application.ResumeAiAssistPort;
import com.opticareer.app.modules.resume.application.ResumeBuilderService;
import com.opticareer.app.modules.resume.domain.ResumeBuilderAssistantEngine;
import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.modules.resume.domain.ResumeContent.*;
import com.opticareer.app.modules.resume.domain.ResumeContentDocumentMapper;
import com.opticareer.app.modules.resume.domain.ResumeTailoringEngine;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog;
import com.opticareer.app.modules.resume.infrastructure.persistence.*;
import com.opticareer.app.modules.resume.rendering.DocxResumeRenderer;
import com.opticareer.app.modules.resume.rendering.PdfResumeRenderer;
import com.opticareer.app.platform.json.Json;
import com.opticareer.app.platform.web.ProblemHandler;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import tools.jackson.databind.ObjectMapper;

class ResumeBuilderControllerAndServiceTest {

    private ResumeTemplateJpaRepository templateRepo;
    private ResumeJpaRepository resumeRepo;
    private ResumeVersionJpaRepository versionRepo;
    private ResumeExportJpaRepository exportRepo;
    private AnalysisApi analysisApi;
    private AccountApi accountApi;
    private IdentityApi identityApi;
    private ResumeAiAssistPort aiAssistPort;
    private PdfResumeRenderer pdfRenderer;
    private ResumeBuilderService service;
    private MockMvc mockMvc;
    private UUID userId;
    private JwtAuthenticationToken auth;

    @BeforeEach
    void setUp() {
        templateRepo = mock(ResumeTemplateJpaRepository.class);
        resumeRepo = mock(ResumeJpaRepository.class);
        versionRepo = mock(ResumeVersionJpaRepository.class);
        exportRepo = mock(ResumeExportJpaRepository.class);
        analysisApi = mock(AnalysisApi.class);
        accountApi = mock(AccountApi.class);
        identityApi = mock(IdentityApi.class);
        aiAssistPort = mock(ResumeAiAssistPort.class);

        when(templateRepo.findByActiveTrueOrderBySortOrderAscNameAsc()).thenReturn(List.of());
        when(aiAssistPort.enhanceQuickTailor(any(), any(), any(), any(), any())).thenReturn(Optional.empty());
        when(aiAssistPort.improveBulletsWithAi(any(), any(), any(), any())).thenReturn(Optional.empty());
        when(aiAssistPort.generateSummariesWithAi(any(), any(), any(), any())).thenReturn(Optional.empty());

        DocumentParserService parser = new DocumentParserService();
        ResumeScoreEngine scoreEngine = new ResumeScoreEngine(
            new AtsScoreCalculator(), new ContentScoreCalculator(), new FormattingScoreCalculator()
        );
        ResumeContentDocumentMapper contentMapper = new ResumeContentDocumentMapper();
        ResumeTailoringEngine tailoringEngine = new ResumeTailoringEngine(scoreEngine, contentMapper);
        ResumeBuilderAssistantEngine assistantEngine = new ResumeBuilderAssistantEngine();
        pdfRenderer = new PdfResumeRenderer();
        DocxResumeRenderer docxRenderer = new DocxResumeRenderer();
        Json json = new Json(new ObjectMapper());

        service = new ResumeBuilderService(
            templateRepo, resumeRepo, versionRepo, exportRepo,
            analysisApi, accountApi, identityApi, parser, scoreEngine,
            contentMapper, tailoringEngine, assistantEngine, aiAssistPort,
            pdfRenderer, docxRenderer, json
        );

        mockMvc = MockMvcBuilders.standaloneSetup(
                new ResumeTemplateController(service),
                new ResumeBuilderController(service)
            )
            .setControllerAdvice(new ProblemHandler())
            .build();

        userId = UUID.randomUUID();
        Jwt jwt = Jwt.withTokenValue("tok")
            .header("alg", "HS256")
            .subject(userId.toString())
            .claim("sid", UUID.randomUUID().toString())
            .build();
        auth = new JwtAuthenticationToken(jwt);

        when(accountApi.profile(userId)).thenReturn(new AccountApi.Profile(
            userId, "Sahadat Hossain", "Sahadat", "Hossain", "DevOps Engineer", "", "United States", null, true
        ));
        when(identityApi.user(userId)).thenReturn(new IdentityApi.UserSummary(
            userId, "sahadatcodeman@gmail.com", true, "ACTIVE"
        ));
    }

    @Test
    void templatesEndpointListsSixCuratedTemplatesAndRendersSvgThumbnails() throws Exception {
        mockMvc.perform(get("/api/v1/resume-templates"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(6))
            .andExpect(jsonPath("$[0].code").value("ATS_MODERN_PROFESSIONAL"))
            .andExpect(jsonPath("$[0].name").value("ATS Modern Professional"))
            .andExpect(jsonPath("$[0].previewUrl").value("/api/v1/resume-templates/ATS_MODERN_PROFESSIONAL/preview.svg"))
            .andExpect(jsonPath("$[0].layoutConfig.accentColor").value("#1E4E79"))
            .andExpect(jsonPath("$[5].code").value("CREATIVE_PROFESSIONAL"));

        mockMvc.perform(get("/api/v1/resume-templates/ATS_MODERN_PROFESSIONAL/preview.svg"))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith("image/svg+xml"))
            .andExpect(content().string(org.hamcrest.Matchers.containsString("ATS Modern Professional")));
    }

    @Test
    void createResumePrefillsContactSavesVersionBeforeFlushAndExportsPdfAndDocx() throws Exception {
        when(resumeRepo.saveAndFlush(any())).thenAnswer(inv -> {
            ResumeEntity e = inv.getArgument(0);
            e.createdAt = Instant.now();
            e.updatedAt = Instant.now();
            return e;
        });

        String createBody = """
            {
              "templateCode": "MODERN_PROFESSIONAL",
              "targetRole": "DevOps Engineer",
              "prefillFromAccount": true
            }
            """;

        var createMvc = mockMvc.perform(post("/api/v1/resumes")
                .principal(auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody))
            .andExpect(status().isCreated())
            .andExpect(header().exists("Location"))
            .andExpect(jsonPath("$.templateCode").value("MODERN_PROFESSIONAL"))
            .andExpect(jsonPath("$.content.contact.fullName").value("Sahadat Hossain"))
            .andExpect(jsonPath("$.content.contact.email").value("sahadatcodeman@gmail.com"))
            .andExpect(jsonPath("$.versionCount").value(1))
            .andReturn();

        // Capture created resume for download test
        var inOrder = inOrder(resumeRepo, versionRepo);
        inOrder.verify(resumeRepo).saveAndFlush(any());
        inOrder.verify(versionRepo).save(any());

        UUID resumeId = UUID.fromString(
            new ObjectMapper().readTree(createMvc.getResponse().getContentAsString()).get("id").asText()
        );
        ResumeEntity saved = new ResumeEntity();
        saved.setId(resumeId);
        saved.setUserId(userId);
        saved.setTitle("Sahadat Hossain — DevOps Engineer");
        saved.setType("SCRATCH");
        saved.setStatus("DRAFT");
        saved.setTemplateCode("MODERN_PROFESSIONAL");
        saved.setCurrentVersionId(UUID.randomUUID());
        saved.setCurrentContent(new ResumeContent(
            new Contact("Sahadat Hossain", "DevOps Engineer", "sahadatcodeman@gmail.com", "+1 555-123-4567",
                "Austin", "TX", "78701", "USA", "github.com/sahadat", "linkedin.com/in/sahadat", ""),
            "DevOps Engineer automating AWS and Kubernetes infrastructure.",
            List.of(),
            new SkillsSection(List.of("AWS", "Docker", "Kubernetes", "Terraform"), List.of(), List.of()),
            List.of(),
            List.of(),
            CareerTarget.empty(),
            List.of()
        ));
        saved.createdAt = Instant.now();
        saved.updatedAt = Instant.now();

        when(resumeRepo.findByIdAndUserIdAndDeletedAtIsNull(resumeId, userId)).thenReturn(Optional.of(saved));
        when(exportRepo.findByVersionIdAndTemplateCodeAndFormat(any(), anyString(), anyString())).thenReturn(Optional.empty());
        when(exportRepo.save(any())).thenAnswer(inv -> inv.getArgument(0));

        mockMvc.perform(get("/api/v1/resumes/" + resumeId + "/download?format=PDF").principal(auth))
            .andExpect(status().isOk())
            .andExpect(content().contentType(MediaType.APPLICATION_PDF))
            .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString(".pdf")));

        mockMvc.perform(get("/api/v1/resumes/" + resumeId + "/download?format=DOCX&templateCode=SILICON_VALLEY").principal(auth))
            .andExpect(status().isOk())
            .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.wordprocessingml.document"))
            .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("Silicon_Valley.docx")));
    }

    @Test
    void quickTailorMultipartParsesUploadedPdfAndCreatesTailoredDraftWithScores() throws Exception {
        byte[] samplePdf = pdfRenderer.render(
            new ResumeContent(
                new Contact("Sahadat Hossain", "Cloud Intern", "sahadatcodeman@gmail.com", "+1 555-123-4567",
                    "Austin", "TX", "", "USA", "", "linkedin.com/in/sahadat", ""),
                "Aspiring cloud engineer.",
                List.of(),
                new SkillsSection(List.of("HTML", "Docker", "Kubernetes", "Terraform"), List.of(), List.of()),
                List.of(new ExperienceItem("1", "Cloud Intern", "TechGiant", "", "", "Austin",
                    "Jan", "2025", "Present", "", true,
                    List.of("Helped deploy Kubernetes apps on AWS with Terraform"))),
                List.of(),
                CareerTarget.empty(),
                List.of()
            ),
            ResumeTemplateCatalog.resolveOrDefault("MINIMAL_ATS")
        );

        UUID stagedFileId = UUID.randomUUID();
        when(analysisApi.storeUploadedFile(eq(userId), any(), eq("application/pdf"), eq("resume.pdf")))
            .thenReturn(new UploadedFileData(stagedFileId, "resume.pdf", "application/pdf", samplePdf.length, "abc", samplePdf));
        when(resumeRepo.saveAndFlush(any())).thenAnswer(inv -> {
            ResumeEntity e = inv.getArgument(0);
            e.createdAt = Instant.now();
            e.updatedAt = Instant.now();
            return e;
        });

        MockMultipartFile file = new MockMultipartFile("file", "resume.pdf", "application/pdf", samplePdf);
        mockMvc.perform(multipart("/api/v1/resumes/quick-tailor")
                .file(file)
                .param("jobDescription", "DevOps Engineer at CloudCore — Kubernetes, Terraform, CI/CD, Docker, AWS")
                .param("targetRole", "DevOps Engineer")
                .principal(auth))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.resume.type").value("TAILORED"))
            .andExpect(jsonPath("$.resume.templateCode").value("ATS_MODERN_PROFESSIONAL"))
            .andExpect(jsonPath("$.scoreBefore").isNumber())
            .andExpect(jsonPath("$.scoreAfter").isNumber())
            .andExpect(jsonPath("$.changeLog").isArray());
    }

    @Test
    void quickTailorWithoutResumeSourceReturns400ValidationFailed() throws Exception {
        mockMvc.perform(multipart("/api/v1/resumes/quick-tailor")
                .param("jobDescription", "DevOps Engineer with Kubernetes")
                .principal(auth))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void wizardAssistantEndpointsReturnStructuredOutputs() throws Exception {
        mockMvc.perform(post("/api/v1/resumes/assist/structure-project")
                .principal(auth)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "projectType": "Academic Project",
                      "role": "Team Developer",
                      "whatDidYouDo": "I researched container orchestration and automated deployment pipelines.",
                      "result": "Reduced deploy errors by 30%",
                      "toolsAndSkills": ["Docker", "Kubernetes"]
                    }
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.projectSummary").isNotEmpty())
            .andExpect(jsonPath("$.resumeBulletPoints.length()").value(3))
            .andExpect(jsonPath("$.skillsIdentified").isArray());
    }
}
