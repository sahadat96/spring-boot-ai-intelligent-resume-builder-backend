package com.opticareer.app.modules.coverletter;

import static org.assertj.core.api.Assertions.assertThat;

import com.opticareer.app.modules.analysis.domain.ParsedDocument;
import com.opticareer.app.modules.analysis.parsing.DocumentParserService;
import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
import com.opticareer.app.modules.coverletter.domain.CoverLetterDocumentMapper;
import com.opticareer.app.modules.coverletter.domain.CoverLetterGeneratorEngine;
import com.opticareer.app.modules.coverletter.domain.CoverLetterGeneratorEngine.CoverLetterScoreResult;
import com.opticareer.app.modules.coverletter.domain.CoverLetterGeneratorEngine.ImproveOutcome;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog.CoverLetterTemplateDefinition;
import com.opticareer.app.modules.coverletter.rendering.DocxCoverLetterRenderer;
import com.opticareer.app.modules.coverletter.rendering.PdfCoverLetterRenderer;
import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.modules.resume.domain.ResumeContent.*;
import java.util.List;
import org.junit.jupiter.api.Test;

class CoverLetterDomainAndRenderersTest {

    private final DocumentParserService parser = new DocumentParserService();
    private final CoverLetterDocumentMapper mapper = new CoverLetterDocumentMapper();
    private final CoverLetterGeneratorEngine engine = new CoverLetterGeneratorEngine();
    private final PdfCoverLetterRenderer pdfRenderer = new PdfCoverLetterRenderer();
    private final DocxCoverLetterRenderer docxRenderer = new DocxCoverLetterRenderer();

    private static CoverLetterContent sampleLetter() {
        return new CoverLetterContent(
            "Maria Rodriguez",
            "maria.rodriguez@email.com",
            "(555) 123-4567",
            "Los Angeles, CA",
            "linkedin.com/in/mariarodriguez",
            "June 9, 2026",
            "Hiring Manager",
            "ABC Technologies, Los Angeles, CA",
            "Dear Hiring Manager,",
            """
            I am excited to apply for the DevOps Engineer position at ABC Technologies. With experience in AWS, Docker, Kubernetes, CI/CD automation, and infrastructure management, I am eager to contribute to your team and help build reliable and scalable systems.

            In my previous roles, I implemented automation and cloud solutions that improved deployment efficiency, reduced downtime, and enhanced system reliability. I enjoy collaborating with cross-functional teams and solving complex technical challenges.

            I would welcome the opportunity to discuss how my skills and experience align with the needs of ABC Technologies. Thank you for your time and consideration. I look forward to hearing from you.""",
            "Sincerely,"
        ).normalized();
    }

    @Test
    void allFiveTemplatesRenderValidSvgThumbnails() {
        assertThat(CoverLetterTemplateCatalog.TEMPLATES).hasSize(5);
        assertThat(CoverLetterTemplateCatalog.TEMPLATES.get(0).code()).isEqualTo("MODERN_PROFESSIONAL");
        assertThat(CoverLetterTemplateCatalog.find("Modern Professional")).isPresent();
        assertThat(CoverLetterTemplateCatalog.find("ATS Classic")).isPresent();

        for (CoverLetterTemplateDefinition tpl : CoverLetterTemplateCatalog.TEMPLATES) {
            String svg = CoverLetterTemplateCatalog.renderPreviewSvg(tpl);
            assertThat(svg).startsWith("<svg").endsWith("</svg>");
            assertThat(svg).contains(tpl.name());
            assertThat(svg).contains(tpl.style().accentColor());
        }
    }

    @Test
    void pdfAndDocxRenderCleanlyAcrossAllFiveTemplatesAndRoundTripThroughParser() {
        CoverLetterContent content = sampleLetter();

        for (CoverLetterTemplateDefinition tpl : CoverLetterTemplateCatalog.TEMPLATES) {
            byte[] pdfBytes = pdfRenderer.render(content, tpl);
            assertThat(pdfBytes.length).isGreaterThan(1000);
            assertThat(new String(pdfBytes, 0, 5)).isEqualTo("%PDF-");

            ParsedDocument parsedPdf = parser.parse(pdfBytes, "application/pdf");
            assertThat(parsedPdf.ocrUsed()).isFalse();
            assertThat(parsedPdf.rawText().toLowerCase()).contains("maria rodriguez");
            assertThat(parsedPdf.rawText()).contains("ABC Technologies");
            assertThat(parsedPdf.rawText()).contains("Dear Hiring Manager,");
            assertThat(parsedPdf.rawText()).contains("Kubernetes");

            byte[] docxBytes = docxRenderer.render(content, tpl);
            assertThat(docxBytes.length).isGreaterThan(1500);
            assertThat(docxBytes[0]).isEqualTo((byte) 0x50);
            assertThat(docxBytes[1]).isEqualTo((byte) 0x4B);

            ParsedDocument parsedDocx = parser.parse(
                docxBytes, "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            );
            assertThat(parsedDocx.rawText().toLowerCase()).contains("maria rodriguez");
            assertThat(parsedDocx.rawText()).contains("ABC Technologies");
            assertThat(parsedDocx.rawText()).contains("Dear Hiring Manager,");
            assertThat(parsedDocx.rawText()).contains("Kubernetes");
        }
    }

    @Test
    void importMapperExtractsStructuredFieldsFromUploadedPdfAndRawText() {
        CoverLetterContent original = sampleLetter();
        byte[] pdfBytes = pdfRenderer.render(original, CoverLetterTemplateCatalog.resolveOrDefault("MODERN_PROFESSIONAL"));
        ParsedDocument parsedPdf = parser.parse(pdfBytes, "application/pdf");

        CoverLetterContent imported = mapper.fromParsedDocument(parsedPdf);
        assertThat(imported.fullName()).isEqualTo("Maria Rodriguez");
        assertThat(imported.email()).isEqualTo("maria.rodriguez@email.com");
        assertThat(imported.phone()).isEqualTo("(555) 123-4567");
        assertThat(imported.linkedinUrl()).contains("linkedin.com/in/mariarodriguez");
        assertThat(imported.date()).isEqualTo("June 9, 2026");
        assertThat(imported.salutation()).isEqualTo("Dear Hiring Manager,");
        assertThat(imported.coverBody()).contains("DevOps Engineer position at ABC Technologies");
        assertThat(imported.closing()).isEqualTo("Sincerely,");
    }

    @Test
    void generateImproveAndScoreCoverLetterWorkDeterministically() {
        ResumeContent resume = new ResumeContent(
            new Contact("Md. Emran Hossain", "DevOps Engineer", "emran@cloudqube.co", "+1 555-0100",
                "Buffalo", "NY", "", "United States", "", "linkedin.com/in/emran", ""),
            "DevOps engineer with AWS, Terraform, Kubernetes, and CI/CD automation experience.",
            List.of(),
            new SkillsSection(List.of("AWS", "Terraform", "Kubernetes", "Docker", "CI/CD"), List.of(), List.of()),
            List.of(new ExperienceItem(
                "exp-1", "Systems Support Engineer", "QUBEE", "", "", "Dhaka, Bangladesh",
                "Mar", "2010", "Apr", "2013", false,
                List.of("Automated deployment pipelines and reduced infrastructure downtime by 30%"),
                ""
            )),
            List.of(),
            new CareerTarget("DevOps Engineer", "Senior", List.of(), List.of()),
            List.of()
        );

        String jd = "DevOps Engineer at CloudCore — CI/CD pipelines, Kubernetes, Terraform, AWS, Docker.";
        String body = engine.generateBaselineBody(
            CoverLetterContent.empty(), resume, "DevOps Engineer", jd, "CloudCore · Series C · Austin, TX", "PROFESSIONAL"
        );
        assertThat(body).contains("CloudCore");
        assertThat(body).contains("AWS");
        assertThat(body).contains("Kubernetes");

        CoverLetterContent oldWeak = new CoverLetterContent(
            "Md. Emran Hossain", "emran@cloudqube.co", "", "Buffalo, NY", "",
            "June 9, 2026", "Hiring Manager", "CloudCore", "To Whom It May Concern,",
            "I am writing this letter to apply for the job. Please find attached my resume. I think I would be a good fit.",
            "Sincerely,"
        );
        ImproveOutcome outcome = engine.improveOldLetter(oldWeak, resume, "DevOps Engineer", jd, "CloudCore · Austin, TX", "PROFESSIONAL");
        assertThat(outcome.scoreAfter()).isGreaterThan(outcome.scoreBefore());
        assertThat(outcome.improvedContent().salutation()).isEqualTo("Dear Hiring Manager,");
        assertThat(outcome.changeLog()).isNotEmpty();

        CoverLetterScoreResult score = engine.scoreCoverLetter(sampleLetter(), "DevOps Engineer", jd);
        assertThat(score.atsScore()).isBetween(60, 100);
        assertThat(score.matchedKeywords()).isNotEmpty();
    }
}
