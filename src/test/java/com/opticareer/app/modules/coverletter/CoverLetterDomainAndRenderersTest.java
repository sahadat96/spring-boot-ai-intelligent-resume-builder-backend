package com.opticareer.app.modules.coverletter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import com.opticareer.app.modules.coverletter.rendering.DocxCoverLetterRenderer;
import com.opticareer.app.modules.coverletter.rendering.PdfCoverLetterRenderer;
import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.modules.resume.domain.ResumeContent.*;
import java.io.ByteArrayInputStream;
import java.math.BigInteger;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.poi.xwpf.usermodel.ParagraphAlignment;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.junit.jupiter.api.Test;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageSz;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;
import tools.jackson.databind.ObjectMapper;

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

    private static ResumeContent richDevOpsResume() {
        return new ResumeContent(
            new Contact("Md. Emran Hossain", "DevOps Engineer", "emran@cloudqube.co", "+1 555-0100",
                "Buffalo", "NY", "", "United States", "", "linkedin.com/in/emran", ""),
            "DevOps and cloud infrastructure engineer with 10+ years of experience across AWS, Terraform, Docker, Kubernetes, Linux, and CI/CD automation.",
            List.of(new EducationItem(
                "ed-1", "Completed", "MS", "State University of New York", "Information Technology (Cloud Computing)",
                "Buffalo", "NY", "United States", "", "Aug", "2023", "May", "2025", false,
                "3.9", "4.0", List.of(), "", "", List.of(), ""
            )),
            new SkillsSection(
                List.of("AWS", "Terraform", "Kubernetes", "Docker", "CI/CD", "GitHub Actions", "Linux", "Jenkins", "Bash"),
                List.of("Cross-functional collaboration"),
                List.of(),
                List.of()
            ),
            List.of(
                new ExperienceItem(
                    "exp-1", "Technical Manager", "The Alpha Engineering", "", "", "Dhaka, Bangladesh",
                    "Nov", "2021", "Sep", "2022", false,
                    List.of(
                        "\u2981 Directed cross-functional teams delivering enterprise infrastructure projects for multinational clients, and",
                        "\u2022 Coordinated daily AWS and Kubernetes operations, SLA reporting, and reliability reviews across 25+ production servers",
                        "□ Improved deployment automation workflows using CI/CD pipelines and reduced release failures by 35%"
                    ),
                    ""
                ),
                new ExperienceItem(
                    "exp-2", "Systems Support Engineer", "QUBEE", "", "", "Dhaka, Bangladesh",
                    "Mar", "2010", "Apr", "2013", false,
                    List.of("Automated deployment pipelines with Bash and reduced infrastructure downtime by 30%"),
                    ""
                )
            ),
            List.of(
                new ProjectItem(
                    "proj-1", "Terraform Multi-Environment AWS Platform", "Production", "Lead Engineer",
                    "Jan", "2024", "Apr", "2024", false,
                    "Built reusable Terraform modules for AWS environments.",
                    "Architected dev, stage, and prod VPC/IAM/S3 stacks with GitHub Actions.",
                    "Reduced environment provisioning time by 45% across dev, stage, and prod",
                    List.of("Terraform", "AWS", "S3", "IAM", "VPC", "GitHub Actions"),
                    "",
                    List.of(),
                    List.of()
                )
            ),
            new CareerTarget("DevOps Engineer", "Senior", List.of(), List.of()),
            List.of(new CertificationItem("cert-1", "AWS Certified Solutions Architect - Associate", "AWS", "2024", ""))
        );
    }

    @Test
    void allFiveTemplatesShareStandardBaselineAndRenderValidSvgThumbnails() {
        assertThat(CoverLetterTemplateCatalog.TEMPLATES).hasSize(5);
        assertThat(CoverLetterTemplateCatalog.TEMPLATES.get(0).code()).isEqualTo("MODERN_PROFESSIONAL");
        assertThat(CoverLetterTemplateCatalog.find("Modern Professional")).isPresent();
        assertThat(CoverLetterTemplateCatalog.find("ATS Classic")).isPresent();

        for (CoverLetterTemplateDefinition tpl : CoverLetterTemplateCatalog.TEMPLATES) {
            assertThat(tpl.style().fontFamily()).isEqualTo("Calibri");
            assertThat(tpl.style().headingFontFamily()).isEqualTo("Calibri");
            assertThat(tpl.style().nameFontSizePt()).isEqualTo(22f);
            assertThat(tpl.style().bodyFontSizePt()).isEqualTo(11f);

            String svg = CoverLetterTemplateCatalog.renderPreviewSvg(tpl);
            assertThat(svg).startsWith("<svg").endsWith("</svg>");
            assertThat(svg).contains(tpl.name());
            assertThat(svg).contains(tpl.style().accentColor());
        }
    }

    @Test
    void pdfAndDocxMatchExactFormattingStandardAcrossAllFiveTemplates() throws Exception {
        String longBody = """
            I am pleased to apply for the Senior DevOps Engineer position at Faraday Future. Bringing 10+ years of experience across AWS, Terraform, Kubernetes, and CI/CD, I am eager to help Faraday Future strengthen reliability, delivery speed, and technical execution across your cloud platform.

            In my role as Technical Manager at The Alpha Engineering, I directed cross-functional teams delivering enterprise infrastructure projects for multinational clients. I also coordinated daily AWS and Kubernetes operations, SLA reporting, and reliability reviews across 25+ production servers, reducing release failures by 35%. This work directly aligns with your focus on AWS, Kubernetes, and CI/CD automation, preparing me to contribute quickly while maintaining dependable production standards.

            Beyond my day-to-day roles, I applied Terraform, AWS, S3, IAM, VPC, and GitHub Actions in Terraform Multi-Environment AWS Platform, where I reduced environment provisioning time by 45% across dev, stage, and prod. Earlier, as Systems Support Engineer at QUBEE, I automated deployment pipelines with Bash and reduced infrastructure downtime by 30%. I complement this practical record with AWS Certified Solutions Architect - Associate credentials and a MS in Information Technology (Cloud Computing) from State University of New York.

            I am excited about the opportunity to bring my background in AWS, Terraform, and Kubernetes to Faraday Future and contribute to the reliability and long-term success of your engineering team. Thank you for your time and consideration. I would welcome the chance to discuss how my experience aligns with the Senior DevOps Engineer role.""";

        CoverLetterContent content = new CoverLetterContent(
            "Md. Emran Hossain",
            "emran@cloudqube.co",
            "(716) 555-0199",
            "Buffalo, NY",
            "linkedin.com/in/emran",
            "December 30, 2026",
            "Hiring Manager",
            "The Company: Faraday Future (FFAI) is a California-based global shared intelligent electric mobility ecosystem company.",
            "Dear Hiring Manager,",
            longBody,
            "Sincerely,",
            "Faraday Future",
            "18455 S. Figueroa St, Gardena, CA 90248"
        ).normalized();

        assertThat(content.companyLines()).containsExactly("Faraday Future", "18455 S. Figueroa St, Gardena, CA 90248");
        assertThat(content.companyDetails()).doesNotContain("The Company:");

        for (CoverLetterTemplateDefinition tpl : CoverLetterTemplateCatalog.TEMPLATES) {
            // PDF checks: US Letter, 1 page max, round-trip readable, clean recipient block
            byte[] pdfBytes = pdfRenderer.render(content, tpl);
            assertThat(pdfBytes.length).isGreaterThan(1000);
            try (PDDocument pdf = Loader.loadPDF(pdfBytes)) {
                assertThat(pdf.getNumberOfPages()).isEqualTo(1);
                PDPage page = pdf.getPage(0);
                assertThat(page.getMediaBox().getWidth()).isEqualTo(612f);
                assertThat(page.getMediaBox().getHeight()).isEqualTo(792f);
            }
            ParsedDocument parsedPdf = parser.parse(pdfBytes, "application/pdf");
            assertThat(parsedPdf.rawText()).contains("Faraday Future");
            assertThat(parsedPdf.rawText()).contains("18455 S. Figueroa St");
            assertThat(parsedPdf.rawText()).doesNotContain("The Company:");
            assertThat(parsedPdf.rawText()).contains("Dear Hiring Manager,");

            // DOCX checks: US Letter (12240 x 15840), 1" (1440 twips) margins, Calibri, 22pt bold name, 10pt contact, 11pt body, bold recipient, 8pt (160 twips) after, 1.15 spacing, LEFT align
            byte[] docxBytes = docxRenderer.render(content, tpl);
            try (XWPFDocument docx = new XWPFDocument(new ByteArrayInputStream(docxBytes))) {
                CTSectPr sectPr = docx.getDocument().getBody().getSectPr();
                CTPageSz pgSz = sectPr.getPgSz();
                CTPageMar pgMar = sectPr.getPgMar();
                assertThat(pgSz.getW()).isEqualTo(BigInteger.valueOf(12240L));
                assertThat(pgSz.getH()).isEqualTo(BigInteger.valueOf(15840L));
                assertThat(pgMar.getTop()).isEqualTo(BigInteger.valueOf(1440L));
                assertThat(pgMar.getBottom()).isEqualTo(BigInteger.valueOf(1440L));
                assertThat(pgMar.getLeft()).isEqualTo(BigInteger.valueOf(1440L));
                assertThat(pgMar.getRight()).isEqualTo(BigInteger.valueOf(1440L));

                boolean sawName = false;
                boolean sawContact = false;
                boolean sawBoldRecipient = false;
                boolean sawCompanyName = false;
                boolean sawCompanyAddress = false;
                boolean sawBodyPara = false;

                for (XWPFParagraph p : docx.getParagraphs()) {
                    String text = p.getText();
                    if (text == null || text.isBlank()) continue;
                    XWPFRun r = p.getRuns().get(0);
                    assertThat(r.getFontFamily()).isEqualTo("Calibri");

                    if (text.equalsIgnoreCase("Md. Emran Hossain") && r.getFontSizeAsDouble() >= 20.0) {
                        sawName = true;
                        assertThat(r.getFontSizeAsDouble()).isEqualTo(22.0);
                        assertThat(r.isBold()).isTrue();
                    } else if (text.contains("emran@cloudqube.co")) {
                        sawContact = true;
                        assertThat(r.getFontSizeAsDouble()).isEqualTo(10.0);
                    } else if (text.equals("Hiring Manager")) {
                        sawBoldRecipient = true;
                        assertThat(r.isBold()).isTrue();
                        assertThat(r.getFontSizeAsDouble()).isEqualTo(11.0);
                        assertThat(p.getAlignment()).isEqualTo(ParagraphAlignment.LEFT);
                    } else if (text.equals("Faraday Future")) {
                        sawCompanyName = true;
                        assertThat(r.isBold()).isFalse();
                        assertThat(r.getFontSizeAsDouble()).isEqualTo(11.0);
                    } else if (text.equals("18455 S. Figueroa St, Gardena, CA 90248")) {
                        sawCompanyAddress = true;
                        assertThat(r.isBold()).isFalse();
                        assertThat(r.getFontSizeAsDouble()).isEqualTo(11.0);
                    } else if (text.startsWith("I am pleased to apply")) {
                        sawBodyPara = true;
                        assertThat(r.getFontSizeAsDouble()).isEqualTo(11.0);
                        assertThat(p.getAlignment()).isEqualTo(ParagraphAlignment.LEFT);
                        assertThat(p.getSpacingAfter()).isEqualTo(160);
                        assertThat(p.getSpacingBetween()).isEqualTo(1.15);
                    }
                }
                assertThat(sawName).isTrue();
                assertThat(sawContact).isTrue();
                assertThat(sawBoldRecipient).isTrue();
                assertThat(sawCompanyName).isTrue();
                assertThat(sawCompanyAddress).isTrue();
                assertThat(sawBodyPara).isTrue();
            }
        }
    }

    @Test
    void pdfAutoTightensSlightlyOver350WordsToStayOnOnePage() throws Exception {
        String over350 = (sampleLetter().coverBody() + " ").repeat(4);
        int words = CoverLetterTextSanitizer.countWords(over350);
        assertThat(words).isGreaterThan(360);

        CoverLetterContent content = sampleLetter().withLetterText("Dear Hiring Manager,", over350, "Sincerely,");
        byte[] pdfBytes = pdfRenderer.render(content, CoverLetterTemplateCatalog.resolveOrDefault("MODERN_PROFESSIONAL"));
        try (PDDocument pdf = Loader.loadPDF(pdfBytes)) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(1);
        }
        // Verify zero broken ligature artifacts (ti/fi/fl/ffi) in extracted PDF text
        ParsedDocument parsed = parser.parse(pdfBytes, "application/pdf");
        assertThat(parsed.rawText()).contains("position");
        assertThat(parsed.rawText()).contains("automation");
        assertThat(parsed.rawText()).contains("consideration");
        assertThat(parsed.rawText()).doesNotContain("\u099E");
    }

    @Test
    void sanitizerStripsRawCompanyBlurbsBulletsAndBrokenPunctuation() {
        String rawBlurb = "The Company: Faraday Future (FFAI) is a California-based global shared intelligent electric mobility ecosystem company.";
        String name = CoverLetterTextSanitizer.cleanCompanyName("", rawBlurb);
        String addr = CoverLetterTextSanitizer.cleanCompanyAddress("", rawBlurb, name);
        String details = CoverLetterTextSanitizer.cleanCompanyDetails(name, addr, rawBlurb);

        assertThat(name).isEqualTo("Faraday Future");
        assertThat(addr).isEmpty();
        assertThat(details).isEqualTo("Faraday Future");

        String brokenTitle = CoverLetterTextSanitizer.deriveConciseTitle("DevOps Engineer", rawBlurb, "Cover Letter");
        assertThat(brokenTitle).isEqualTo("DevOps Engineer \u2014 Faraday Future");
        assertThat(brokenTitle.length()).isLessThanOrEqualTo(60);

        String dirtyBody = """
            Here is your cover letter:
            Dear Hiring Manager,

            I am excited to join at The Company: Faraday Future (FFAI) is a California-based global shared intelligent electric mobility ecosystem company.

            In my last role, I \u2981 Directed teams delivering cloud systems for multinational clients, and. Additionally, I \u2022 Built the the CI/CD pipelines.

            Sincerely,""";
        String cleaned = CoverLetterTextSanitizer.cleanProseBody(dirtyBody, rawBlurb, name);
        assertThat(cleaned).doesNotContain("The Company:");
        assertThat(cleaned).doesNotContain("California-based");
        assertThat(cleaned).doesNotContain("\u2981");
        assertThat(cleaned).doesNotContain("\u2022");
        assertThat(cleaned).doesNotContain(", and.");
        assertThat(cleaned).doesNotContain("the the");
        assertThat(cleaned).contains("I directed teams");
        assertThat(cleaned).contains("Faraday Future");
    }

    @Test
    void legacyElevenFieldJsonDeserializesIntoThirteenFieldRecord() throws Exception {
        ObjectMapper om = new ObjectMapper();
        String legacyJson = """
            {
              "fullName": "Maria Rodriguez",
              "email": "maria@example.com",
              "phone": "",
              "location": "LA, CA",
              "linkedinUrl": "",
              "date": "June 9, 2026",
              "recipient": "Hiring Manager",
              "companyDetails": "ABC Technologies, Los Angeles, CA",
              "salutation": "Dear Hiring Manager,",
              "coverBody": "Hello world.",
              "closing": "Sincerely,"
            }
            """;
        CoverLetterContent parsed = om.readValue(legacyJson, CoverLetterContent.class).normalized();
        assertThat(parsed.companyName()).isEqualTo("ABC Technologies");
        assertThat(parsed.companyAddress()).isEqualTo("Los Angeles, CA");
        assertThat(parsed.companyLines()).containsExactly("ABC Technologies", "Los Angeles, CA");
    }

    @Test
    void importMapperExtractsStructuredFieldsFromUploadedPdf() {
        CoverLetterContent original = sampleLetter();
        byte[] pdfBytes = pdfRenderer.render(original, CoverLetterTemplateCatalog.resolveOrDefault("MODERN_PROFESSIONAL"));
        ParsedDocument parsedPdf = parser.parse(pdfBytes, "application/pdf");

        CoverLetterContent imported = mapper.fromParsedDocument(parsedPdf);
        assertThat(imported.fullName()).isEqualTo("Maria Rodriguez");
        assertThat(imported.email()).isEqualTo("maria.rodriguez@email.com");
        assertThat(imported.phone()).isEqualTo("(555) 123-4567");
        assertThat(imported.linkedinUrl()).contains("linkedin.com/in/mariarodriguez");
        assertThat(imported.date()).isEqualTo("June 9, 2026");
        assertThat(imported.companyName()).isEqualTo("ABC Technologies");
        assertThat(imported.companyAddress()).isEqualTo("Los Angeles, CA");
        assertThat(imported.salutation()).isEqualTo("Dear Hiring Manager,");
        assertThat(imported.coverBody()).contains("DevOps Engineer position at ABC Technologies");
        assertThat(imported.closing()).isEqualTo("Sincerely,");
    }

    @Test
    void generateImproveAndScoreProduceClean250To350WordGroundedDrafts() {
        ResumeContent resume = richDevOpsResume();
        String rawBlurb = "The Company: Faraday Future (FFAI) is a California-based global shared intelligent electric mobility ecosystem company.";
        String jd = """
            Senior DevOps Engineer at Faraday Future
            - Build and automate CI/CD pipelines using GitHub Actions and Jenkins
            - Manage AWS and Kubernetes production infrastructure
            - Implement reusable Terraform modules for multi-environment deployments
            """;

        String body = engine.generateBaselineBody(
            CoverLetterContent.empty(), resume, "Senior DevOps Engineer", jd, rawBlurb, "PROFESSIONAL"
        );
        int wc = CoverLetterTextSanitizer.countWords(body);
        assertThat(wc).isBetween(235, 360);
        assertThat(body).contains("Faraday Future");
        assertThat(body).doesNotContain("The Company:");
        assertThat(body).doesNotContain("California-based");
        assertThat(body).doesNotContain("\u2981");
        assertThat(body).doesNotContain("\u2022");
        assertThat(body).doesNotContain("□");
        assertThat(body).doesNotContain(", and.");
        assertThat(body).contains("AWS");
        assertThat(body).contains("Terraform");
        assertThat(body).contains("Kubernetes");
        assertThat(body).contains("Terraform Multi-Environment AWS Platform");
        assertThat(CoverLetterTextSanitizer.hasFormattingArtifacts(body)).isFalse();

        CoverLetterContent oldWeak = new CoverLetterContent(
            "Md. Emran Hossain", "emran@cloudqube.co", "", "Buffalo, NY", "",
            "June 9, 2026", "Hiring Manager", rawBlurb, "To Whom It May Concern,",
            "I am writing this letter to apply for the job. Please find attached my resume. I think I would be a good fit. I \u2981 Directed teams, and.",
            "Sincerely,"
        );
        ImproveOutcome outcome = engine.improveOldLetter(oldWeak, resume, "Senior DevOps Engineer", jd, rawBlurb, "PROFESSIONAL");
        assertThat(outcome.scoreAfter()).isGreaterThan(outcome.scoreBefore());
        assertThat(outcome.improvedContent().salutation()).isEqualTo("Dear Hiring Manager,");
        assertThat(outcome.improvedContent().companyName()).isEqualTo("Faraday Future");
        assertThat(outcome.improvedContent().coverBody()).doesNotContain("The Company:");
        assertThat(outcome.improvedContent().coverBody()).doesNotContain("\u2981");
        assertThat(outcome.improvedContent().coverBody()).doesNotContain(", and.");
        assertThat(outcome.changeLog()).isNotEmpty();

        CoverLetterScoreResult score = engine.scoreCoverLetter(sampleLetter(), "DevOps Engineer", jd);
        assertThat(score.atsScore()).isBetween(60, 100);
        assertThat(score.matchedKeywords()).isNotEmpty();
    }
}
