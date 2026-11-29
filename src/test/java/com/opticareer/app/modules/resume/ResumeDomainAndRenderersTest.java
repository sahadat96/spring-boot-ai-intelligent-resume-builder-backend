package com.opticareer.app.modules.resume;

import static org.assertj.core.api.Assertions.assertThat;

import com.opticareer.app.modules.analysis.domain.AnalysisResult;
import com.opticareer.app.modules.analysis.domain.ParsedDocument;
import com.opticareer.app.modules.analysis.parsing.DocumentParserService;
import com.opticareer.app.modules.analysis.scoring.AtsScoreCalculator;
import com.opticareer.app.modules.analysis.scoring.ContentScoreCalculator;
import com.opticareer.app.modules.analysis.scoring.FormattingScoreCalculator;
import com.opticareer.app.modules.analysis.scoring.ResumeScoreEngine;
import com.opticareer.app.modules.resume.domain.ResumeBuilderAssistantEngine;
import com.opticareer.app.modules.resume.domain.ResumeBuilderAssistantEngine.*;
import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.modules.resume.domain.ResumeContent.*;
import com.opticareer.app.modules.resume.domain.ResumeContentDocumentMapper;
import com.opticareer.app.modules.resume.domain.ResumeTailoringEngine;
import com.opticareer.app.modules.resume.domain.ResumeTailoringEngine.TailoringOutcome;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.TemplateDefinition;
import com.opticareer.app.modules.resume.rendering.DocxResumeRenderer;
import com.opticareer.app.modules.resume.rendering.PdfResumeRenderer;
import java.util.List;
import org.junit.jupiter.api.Test;

class ResumeDomainAndRenderersTest {

    private final DocumentParserService parser = new DocumentParserService();
    private final ResumeScoreEngine scoreEngine = new ResumeScoreEngine(
        new AtsScoreCalculator(),
        new ContentScoreCalculator(),
        new FormattingScoreCalculator()
    );
    private final ResumeContentDocumentMapper mapper = new ResumeContentDocumentMapper();
    private final ResumeTailoringEngine tailoringEngine = new ResumeTailoringEngine(scoreEngine, mapper);
    private final ResumeBuilderAssistantEngine assistantEngine = new ResumeBuilderAssistantEngine();
    private final PdfResumeRenderer pdfRenderer = new PdfResumeRenderer();
    private final DocxResumeRenderer docxRenderer = new DocxResumeRenderer();

    private static ResumeContent sampleContent() {
        return new ResumeContent(
            new Contact(
                "Sahadat Hossain",
                "DevOps Engineer",
                "sahadatcodeman@gmail.com",
                "+1 (555) 123-4567",
                "Austin",
                "Texas",
                "78701",
                "United States",
                "github.com/sahadat",
                "linkedin.com/in/sahadat-hossain",
                "sahadathossain.dev"
            ),
            "Results-driven DevOps Engineer with hands-on experience automating CI/CD pipelines, containerized Kubernetes clusters, and Terraform infrastructure across AWS environments.",
            List.of(
                new EducationItem(
                    "edu-1", "Completed", "Bachelor of Science",
                    "University of Texas at Austin", "Computer Science",
                    "Austin", "TX", "United States", "Cloud Computing",
                    "September", "2020", "May", "2024", false,
                    "3.85", "4.00",
                    List.of("Cloud Computing", "Network Security"),
                    "Securing Distributed Systems", "Cloud Security",
                    List.of("Presented cloud security research project at university symposium.")
                )
            ),
            new SkillsSection(
                List.of("Python", "Linux", "AWS", "Docker", "Kubernetes", "Terraform", "CI/CD"),
                List.of("Cross-functional Collaboration", "Incident Response"),
                List.of(new LanguageItem("lang-1", "English", "Professional working proficiency", "IELTS", "8.0"))
            ),
            List.of(
                new ExperienceItem(
                    "exp-1", "Cloud Operations Intern", "TechGiant",
                    "Internship", "", "Austin, TX",
                    "January", "2025", "Present", "", true,
                    List.of(
                        "Helped maintain CI/CD pipelines with GitHub Actions",
                        "Administered 40+ Linux servers, reducing downtime by 18%",
                        "Automated Terraform infrastructure deployments for Kubernetes clusters in AWS"
                    )
                )
            ),
            List.of(
                new ProjectItem(
                    "proj-1", "Cloud Automation Pipeline", "Academic Project", "Team Developer",
                    "January", "2024", "May", "2024", false,
                    "Automated multi-service deployment workflow on AWS EKS.",
                    "Engineered Kubernetes manifests and GitHub Actions deployment pipeline",
                    "Cut release turnaround by 45%",
                    List.of("Kubernetes", "Docker", "Terraform"),
                    "github.com/sahadat/cloud-pipeline",
                    List.of("Built containerized microservice pipeline using Docker, Kubernetes, and Terraform."),
                    List.of("Kubernetes", "Docker", "Terraform")
                )
            ),
            new CareerTarget(
                "DevOps Engineer",
                "Entry-Level",
                List.of("Building technology", "Organizing projects"),
                List.of("Learning and growth", "Using my current skills")
            ),
            List.of(
                new CertificationItem("cert-1", "AWS Certified SysOps Administrator", "Amazon Web Services", "2025", "")
            )
        );
    }

    @Test
    void allSixTemplatesExcludeAcademicAndFeatureAtsModernProfessionalFirst() {
        assertThat(ResumeTemplateCatalog.TEMPLATES).hasSize(6);
        assertThat(ResumeTemplateCatalog.TEMPLATES.get(0).code()).isEqualTo("ATS_MODERN_PROFESSIONAL");
        assertThat(ResumeTemplateCatalog.TEMPLATES.get(0).name()).isEqualTo("ATS Modern Professional");
        assertThat(ResumeTemplateCatalog.TEMPLATES).noneMatch(t -> "CLASSIC_ACADEMIC".equals(t.code()));
        assertThat(ResumeTemplateCatalog.find("ATS Modern Professional")).isPresent();
        assertThat(ResumeTemplateCatalog.find("Minimal ATS")).isPresent();
        assertThat(ResumeTemplateCatalog.find("Silicon valley")).isPresent();

        for (TemplateDefinition tpl : ResumeTemplateCatalog.TEMPLATES) {
            String svg = ResumeTemplateCatalog.renderPreviewSvg(tpl);
            assertThat(svg).startsWith("<svg").endsWith("</svg>");
            assertThat(svg).contains(tpl.name());
            assertThat(svg).contains(tpl.style().accentColor());
        }
    }

    @Test
    void atsModernProfessionalReproducesClientUploadedMultiPageLayoutInPdfAndDocx() {
        ResumeContent emranResume = new ResumeContent(
            new Contact(
                "Md. Emran Hossain",
                "DEVOPS ENGINEER | CLOUD & INFRASTRUCTURE OPERATIONS",
                "example@cloudqube.co",
                "+1 929-570-TEST",
                "San Francisco",
                "California",
                "",
                "United States",
                "",
                "",
                ""
            ),
            "DevOps and cloud infrastructure professional with 10+ years of enterprise systems, server, networking, and technical operations experience, strengthened by hands-on AWS, Terraform, Docker, Kubernetes, Linux, and CI/CD projects.",
            List.of(
                new EducationItem(
                    "edu-1", "Completed", "Master of Science in Information Technology – Cloud Computing",
                    "Westcliff University", "Cloud Computing", "California", "", "California", "",
                    "", "", "", "2025", false, "", "", List.of(), "", "", List.of(), "Summa Cum Laude"
                ),
                new EducationItem(
                    "edu-2", "Completed", "Bachelor of Science in Electronics and Telecommunication Engineering",
                    "Southeast University", "Engineering", "", "", "Bangladesh", "",
                    "", "", "", "2012", false, "", "", List.of(), "", "", List.of(), ""
                )
            ),
            new SkillsSection(
                List.of("AWS", "Terraform", "Docker", "Kubernetes", "Jenkins", "Linux", "Git", "Bash"),
                List.of("Incident Response", "Technical Documentation"),
                List.of(),
                List.of(
                    new SkillCategory("Cloud", "AWS: EC2, S3, IAM, VPC, Route 53, CloudWatch, ELB/ALB, Auto Scaling, ACM, CloudFront; Azure fundamentals"),
                    new SkillCategory("Infrastructure as Code", "Terraform: reusable modules, S3 remote state, environment-specific dev/stage/prod configurations"),
                    new SkillCategory("Containers & Orchestration", "Docker, Dockerfiles, image/container lifecycle, Kubernetes, K3s, services and deployments"),
                    new SkillCategory("CI/CD & Source Control", "Git, GitHub, Jenkins, GitHub Actions concepts, automated build/deploy workflows"),
                    new SkillCategory("Systems & Networking", "Linux, Windows Server, Active Directory, Group Policy, TCP/IP, DNS, VPN, firewalls, load balancing"),
                    new SkillCategory("Automation & Operations", "Bash, Go fundamentals, CloudWatch, logging, metrics, alerts, incident response, SOPs")
                )
            ),
            List.of(
                new ExperienceItem(
                    "exp-1", "Technical Manager", "The Alpha Engineering", "", "", "Dhaka, Bangladesh",
                    "Nov", "2021", "Sep", "2022", false,
                    List.of(
                        "Coordinated daily technical operations, cross-functional teams, client communication, staff development, and service-improvement initiatives.",
                        "Prepared operational and employee-performance reports, managed competing priorities, and maintained accountability for technical outcomes.",
                        "Trained staff and junior managers while supporting consistent delivery of business and technical services."
                    ),
                    ""
                ),
                new ExperienceItem(
                    "exp-2", "Deputy Manager / Assistant Manager / Senior Executive", "Tech Valley Solutions Ltd.", "", "", "Dhaka, Bangladesh",
                    "May", "2013", "Oct", "2021", false,
                    List.of(
                        "Administered Windows/Linux servers, Active Directory, user access, permissions, Group Policy, storage, file/print services, and third-party enterprise applications.",
                        "Monitored infrastructure and investigated performance, availability, hardware, software, and TCP/IP connectivity issues to restore service and reduce disruption.",
                        "Supported routers, switches, firewalls, VPNs, load balancers, server hardware, endpoints, and secure network connectivity across client environments.",
                        "Coordinated with global service-desk teams on incident triage, escalation, resolution, stakeholder communication, and operational reporting.",
                        "Created technical procedures, support documentation, backup/archival practices, end-user reporting processes, and system/network designs.",
                        "Supervised and mentored IT personnel and contributed to security controls, infrastructure planning, maintenance, and continuous improvement."
                    ),
                    "Selected enterprise environments: Ericsson, Novartis, Nokia, Carrefour, BASF, Master Builders Solutions, Philip Morris International, and Wärtsilä."
                ),
                new ExperienceItem(
                    "exp-3", "Systems Support Engineer", "QUBEE (Augere Wireless Broadband Bangladesh Ltd.)", "", "", "Dhaka, Bangladesh",
                    "Mar", "2010", "Apr", "2013", false,
                    List.of(
                        "Installed and configured operating systems, client devices, software, network connectivity, and peripheral hardware.",
                        "Resolved onsite and remote hardware, software, and networking incidents and documented support activity and outcomes."
                    ),
                    ""
                )
            ),
            List.of(
                new ProjectItem(
                    "p-1", "Terraform Multi-Environment AWS Platform", "Technical Project", "", "", "", "", "", false,
                    "", "", "", List.of("Terraform", "AWS", "S3", "IAM", "VPC"), "",
                    List.of(
                        "Built reusable network, security-group, storage, and IAM modules for development, staging, and production environments.",
                        "Configured S3 remote state and used environment-specific configuration for repeatable deployments."
                    ),
                    List.of()
                ),
                new ProjectItem(
                    "p-2", "Kubernetes Operations Lab", "Technical Project", "", "", "", "", "", false,
                    "", "", "", List.of("Kubernetes", "K3s", "Docker", "Linux"), "",
                    List.of(
                        "Deployed and managed test workloads, services, and container orchestration components in an EC2-based K3s environment."
                    ),
                    List.of()
                )
            ),
            new CareerTarget("DevOps Engineer", "Senior", List.of(), List.of()),
            List.of(
                new CertificationItem("c-1", "AWS Certified Solutions Architect – Associate (SAA-C02)", "", "", ""),
                new CertificationItem("c-2", "Red Hat Certified System Administrator (RHCSA)", "", "", "")
            ),
            List.of("RHCE", "Docker", "CCNA Routing & Switching", "Microsoft Exchange Server 2013", "Enterprise security and print-server technologies")
        );

        TemplateDefinition flagship = ResumeTemplateCatalog.resolveOrDefault("ATS_MODERN_PROFESSIONAL");
        byte[] pdfBytes = pdfRenderer.render(emranResume, flagship);
        ParsedDocument parsedPdf = parser.parse(pdfBytes, "application/pdf");

        assertThat(parsedPdf.pageCount()).isGreaterThanOrEqualTo(2);
        assertThat(parsedPdf.ocrUsed()).isFalse();
        String normalizedPdfText = parsedPdf.rawText().replaceAll("\\s+", " ");
        assertThat(normalizedPdfText).contains("MD. EMRAN HOSSAIN");
        assertThat(normalizedPdfText).contains("TECHNICAL SKILLS");
        assertThat(normalizedPdfText).contains("Infrastructure as Code");
        assertThat(normalizedPdfText).contains("Selected enterprise environments: Ericsson");
        assertThat(normalizedPdfText).contains("Master of Science in Information Technology – Cloud Computing | Westcliff University, California | 2025 | Summa Cum Laude");
        assertThat(normalizedPdfText).contains("PROFESSIONAL TRAINING");
        assertThat(normalizedPdfText).contains("Md. Emran Hossain | DEVOPS ENGINEER Resume | 1");

        AnalysisResult eval = scoreEngine.analyze(parsedPdf, "DevOps Engineer", null);
        assertThat(eval.atsScore()).isGreaterThanOrEqualTo(85);

        byte[] docxBytes = docxRenderer.render(emranResume, flagship);
        ParsedDocument parsedDocx = parser.parse(docxBytes, "application/vnd.openxmlformats-officedocument.wordprocessingml.document");
        assertThat(parsedDocx.rawText()).contains("MD. EMRAN HOSSAIN");
        assertThat(parsedDocx.rawText()).contains("Terraform Multi-Environment AWS Platform");
        assertThat(parsedDocx.rawText()).contains("PROFESSIONAL TRAINING");
    }

    @Test
    void exportedPdfAndDocxRoundTripCleanlyThroughAtsParserAndScoreEngineAcrossAllTemplates() {
        ResumeContent content = sampleContent();

        for (TemplateDefinition tpl : ResumeTemplateCatalog.TEMPLATES) {
            byte[] pdfBytes = pdfRenderer.render(content, tpl);
            assertThat(pdfBytes.length).isGreaterThan(1000);
            assertThat(new String(pdfBytes, 0, 5)).isEqualTo("%PDF-");

            ParsedDocument parsedPdf = parser.parse(pdfBytes, "application/pdf");
            assertThat(parsedPdf.ocrUsed()).isFalse();
            assertThat(parsedPdf.rawText()).contains("Sahadat Hossain");
            assertThat(parsedPdf.rawText()).contains("TechGiant");
            assertThat(parsedPdf.rawText()).contains("Kubernetes");
            AnalysisResult pdfScore = scoreEngine.analyze(parsedPdf, "DevOps Engineer", null);
            assertThat(pdfScore.atsScore()).isGreaterThanOrEqualTo(75);
            assertThat(pdfScore.overallScore()).isGreaterThanOrEqualTo(70);

            byte[] docxBytes = docxRenderer.render(content, tpl);
            assertThat(docxBytes.length).isGreaterThan(1500);
            assertThat(docxBytes[0]).isEqualTo((byte) 0x50); // PK zip header
            assertThat(docxBytes[1]).isEqualTo((byte) 0x4B);

            ParsedDocument parsedDocx = parser.parse(
                docxBytes, "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
            );
            assertThat(parsedDocx.rawText()).contains("Sahadat Hossain");
            assertThat(parsedDocx.rawText()).contains("Cloud Operations Intern");
            AnalysisResult docxScore = scoreEngine.analyze(parsedDocx, "DevOps Engineer", null);
            assertThat(docxScore.atsScore()).isGreaterThanOrEqualTo(75);
        }
    }

    @Test
    void quickTailorReordersVerifiedSkillsPolishesBulletsAndPreservesTruth() {
        Contact baseContact = sampleContent().contact();
        ResumeContent raw = new ResumeContent(
            new Contact(
                baseContact.fullName(), "General IT", baseContact.email(), baseContact.phone(),
                baseContact.city(), baseContact.state(), baseContact.zipCode(), baseContact.country(),
                baseContact.githubOrPortfolio(), baseContact.linkedinUrl(), baseContact.websiteUrl()
            ),
            "Looking for an engineering role.",
            sampleContent().education(),
            new SkillsSection(List.of("Python", "HTML", "Kubernetes", "Terraform", "Docker"), List.of(), List.of()),
            sampleContent().experience(),
            sampleContent().projects(),
            CareerTarget.empty(),
            sampleContent().certifications()
        );

        String jd = "DevOps Engineer at CloudCore — Must have Kubernetes, Terraform, CI/CD, AWS, Docker, and GitHub Actions experience.";
        TailoringOutcome outcome = tailoringEngine.tailor(raw, "DevOps Engineer", jd);

        // Kubernetes, Terraform, Docker prioritized ahead of unrequested HTML
        List<String> reordered = outcome.tailoredContent().skills().coreSkills();
        assertThat(reordered.subList(0, 3)).containsExactlyInAnyOrder("Kubernetes", "Terraform", "Docker");
        // Must NEVER invent unverified tools not present anywhere on candidate resume (e.g. Ansible or Jenkins)
        assertThat(reordered).doesNotContain("Ansible", "Jenkins");
        // Passive bullet "Helped maintain..." improved cleanly
        assertThat(outcome.tailoredContent().experience().get(0).bullets())
            .anyMatch(b -> b.startsWith("Collaborated to maintain") || b.startsWith("Automated Terraform"));
        assertThat(outcome.scoreAfter()).isGreaterThanOrEqualTo(outcome.scoreBefore());
        assertThat(outcome.changeLog()).isNotEmpty();
    }

    @Test
    void parsedResumeTextExtractsStructuredBuilderContentCleanly() {
        byte[] pdfBytes = pdfRenderer.render(sampleContent(), ResumeTemplateCatalog.resolveOrDefault("MINIMAL_ATS"));
        ParsedDocument parsed = parser.parse(pdfBytes, "application/pdf");

        ResumeContent extracted = mapper.fromParsedDocument(parsed, "DevOps Engineer");
        assertThat(extracted.contact().fullName()).contains("Sahadat Hossain");
        assertThat(extracted.contact().email()).isEqualTo("sahadatcodeman@gmail.com");
        assertThat(extracted.experience()).isNotEmpty();
        assertThat(extracted.education()).isNotEmpty();
        assertThat(extracted.skills().coreSkills()).isNotEmpty();
    }

    @Test
    void builderAssistantsGenerateContextualOutputsWithoutHardcodedMocks() {
        ResumeContent content = sampleContent();

        List<ImprovedBullet> improved = assistantEngine.improveBullets(
            List.of("Helped deploy services on AWS", "Administered 40+ Linux servers, reducing downtime by 18%"),
            "Cloud Operations Intern",
            "DevOps Engineer"
        );
        assertThat(improved).hasSize(2);
        assertThat(improved.get(0).improved()).startsWith("Collaborated to deploy");

        SkillSuggestions skills = assistantEngine.suggestSkills(content, "DevOps Engineer", 6);
        assertThat(skills.recommendedCoreSkills()).doesNotContain("Docker", "Kubernetes", "Terraform");
        assertThat(skills.recommendedCoreSkills()).isNotEmpty();

        StructuredProjectOutput proj = assistantEngine.structureProject(
            null,
            "Academic Project",
            "Team Developer",
            "I researched Kubernetes autoscaling, organized cluster metrics in Excel, and presented findings with my team.",
            "Improved HPA scaling responsiveness by 25%",
            List.of("Kubernetes", "Excel")
        );
        assertThat(proj.projectSummary()).contains("Kubernetes").contains("25%");
        assertThat(proj.resumeBulletPoints()).hasSize(3);
        assertThat(proj.skillsIdentified()).contains("Kubernetes", "Excel", "Research & Analysis");

        List<CareerRoleSuggestion> roles = assistantEngine.suggestCareerTargets(
            content, List.of("Building technology", "Organizing projects"), List.of("Learning and growth"), 3
        );
        assertThat(roles).hasSize(3);
        assertThat(roles.get(0).roleTitle()).isIn("DevOps Engineer", "Cloud Engineer", "Platform Engineer", "Site Reliability Engineer");

        List<SummaryOption> summaries = assistantEngine.generateSummaries(content, "DevOps Engineer", "Entry Level");
        assertThat(summaries).hasSize(3);
        assertThat(summaries).allSatisfy(s -> assertThat(s.text()).contains("DevOps Engineer"));
    }
}
