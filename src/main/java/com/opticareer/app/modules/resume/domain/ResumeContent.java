package com.opticareer.app.modules.resume.domain;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

/**
 * Canonical schema v1 JSONB structure persisted in {@code resume.resumes.current_content}
 * and immutable {@code resume.resume_versions.content}. Maps 1-to-1 with the 8-step
 * Resume Builder wizard, Live Preview pane, and categorized ATS Modern Professional format.
 */
@Schema(name = "ResumeContent", description = "Complete structured resume payload stored cleanly in JSONB and rendered 1-to-1 across Live Preview, PDF, and DOCX")
public record ResumeContent(
    Contact contact,
    @Schema(description = "Professional summary text", example = "DevOps and cloud infrastructure engineer with AWS, Terraform, Docker, Kubernetes, and CI/CD experience.")
    String summary,
    List<EducationItem> education,
    SkillsSection skills,
    List<ExperienceItem> experience,
    List<ProjectItem> projects,
    CareerTarget careerTarget,
    List<CertificationItem> certifications,
    @Schema(description = "Optional dot-separated items for PROFESSIONAL TRAINING section (e.g. RHCE, Docker, CCNA)", example = "[\"RHCE\", \"Docker\", \"CCNA Routing & Switching\"]")
    List<String> professionalTraining
) {
    public ResumeContent(
        Contact contact,
        String summary,
        List<EducationItem> education,
        SkillsSection skills,
        List<ExperienceItem> experience,
        List<ProjectItem> projects,
        CareerTarget careerTarget,
        List<CertificationItem> certifications
    ) {
        this(contact, summary, education, skills, experience, projects, careerTarget, certifications, List.of());
    }

    public static ResumeContent empty() {
        return new ResumeContent(
            Contact.empty(),
            "",
            List.of(),
            SkillsSection.empty(),
            List.of(),
            List.of(),
            CareerTarget.empty(),
            List.of(),
            List.of()
        );
    }

    public ResumeContent normalized() {
        return new ResumeContent(
            contact != null ? contact.normalized() : Contact.empty(),
            summary != null ? summary.strip() : "",
            education != null ? education.stream().map(EducationItem::normalized).toList() : List.of(),
            skills != null ? skills.normalized() : SkillsSection.empty(),
            experience != null ? experience.stream().map(ExperienceItem::normalized).toList() : List.of(),
            projects != null ? projects.stream().map(ProjectItem::normalized).toList() : List.of(),
            careerTarget != null ? careerTarget.normalized() : CareerTarget.empty(),
            certifications != null ? certifications.stream().map(CertificationItem::normalized).toList() : List.of(),
            cleanList(professionalTraining)
        );
    }

    public ResumeContent withContact(Contact nextContact) {
        return new ResumeContent(nextContact, summary, education, skills, experience, projects, careerTarget, certifications, professionalTraining);
    }

    public ResumeContent withSummary(String nextSummary) {
        return new ResumeContent(contact, nextSummary, education, skills, experience, projects, careerTarget, certifications, professionalTraining);
    }

    public ResumeContent withSkills(SkillsSection nextSkills) {
        return new ResumeContent(contact, summary, education, nextSkills, experience, projects, careerTarget, certifications, professionalTraining);
    }

    public ResumeContent withExperience(List<ExperienceItem> nextExperience) {
        return new ResumeContent(contact, summary, education, skills, nextExperience, projects, careerTarget, certifications, professionalTraining);
    }

    public ResumeContent withCareerTarget(CareerTarget nextTarget) {
        return new ResumeContent(contact, summary, education, skills, experience, projects, nextTarget, certifications, professionalTraining);
    }

    public record Contact(
        String fullName,
        String targetRoleTitle,
        String email,
        String phone,
        String city,
        String state,
        String zipCode,
        String country,
        String githubOrPortfolio,
        String linkedinUrl,
        String websiteUrl
    ) {
        public static Contact empty() {
            return new Contact("", "", "", "", "", "", "", "", "", "", "");
        }

        public Contact normalized() {
            return new Contact(
                clean(fullName),
                clean(targetRoleTitle),
                clean(email),
                clean(phone),
                clean(city),
                clean(state),
                clean(zipCode),
                clean(country),
                clean(githubOrPortfolio),
                clean(linkedinUrl),
                clean(websiteUrl)
            );
        }
    }

    public record EducationItem(
        String id,
        String status,
        String degree,
        String institution,
        String fieldOfStudy,
        String city,
        String state,
        String country,
        String specialization,
        String startMonth,
        String startYear,
        String endMonth,
        String endYear,
        boolean currentlyStudying,
        String gpa,
        String gpaScale,
        List<String> relevantCoursework,
        String thesisTitle,
        String researchArea,
        List<String> achievements,
        @Schema(description = "Optional academic honors/distinction displayed inline in Education (e.g. Summa Cum Laude)", example = "Summa Cum Laude")
        String honors
    ) {
        public EducationItem(
            String id, String status, String degree, String institution, String fieldOfStudy,
            String city, String state, String country, String specialization,
            String startMonth, String startYear, String endMonth, String endYear,
            boolean currentlyStudying, String gpa, String gpaScale,
            List<String> relevantCoursework, String thesisTitle, String researchArea,
            List<String> achievements
        ) {
            this(id, status, degree, institution, fieldOfStudy, city, state, country, specialization,
                startMonth, startYear, endMonth, endYear, currentlyStudying, gpa, gpaScale,
                relevantCoursework, thesisTitle, researchArea, achievements, "");
        }

        public EducationItem normalized() {
            return new EducationItem(
                ensureId(id),
                clean(status),
                clean(degree),
                clean(institution),
                clean(fieldOfStudy),
                clean(city),
                clean(state),
                clean(country),
                clean(specialization),
                clean(startMonth),
                clean(startYear),
                clean(endMonth),
                clean(endYear),
                currentlyStudying,
                clean(gpa),
                clean(gpaScale),
                cleanList(relevantCoursework),
                clean(thesisTitle),
                clean(researchArea),
                cleanList(achievements),
                clean(honors)
            );
        }
    }

    @Schema(description = "Grouped skill category row rendered as a 2-column TECHNICAL SKILLS table in ATS Modern Professional")
    public record SkillCategory(
        @Schema(description = "Category label (left column)", example = "Cloud")
        String category,
        @Schema(description = "Comma/semicolon-separated skills under this category (right column)", example = "AWS: EC2, S3, IAM, VPC, CloudWatch, ALB; Azure fundamentals")
        String items
    ) {
        public SkillCategory normalized() {
            return new SkillCategory(clean(category), clean(items));
        }
    }

    public record SkillsSection(
        List<String> coreSkills,
        List<String> professionalSkills,
        List<LanguageItem> languages,
        @Schema(description = "Optional grouped TECHNICAL SKILLS rows (auto-derived from coreSkills if omitted)")
        List<SkillCategory> skillCategories
    ) {
        public SkillsSection(
            List<String> coreSkills,
            List<String> professionalSkills,
            List<LanguageItem> languages
        ) {
            this(coreSkills, professionalSkills, languages, List.of());
        }

        public static SkillsSection empty() {
            return new SkillsSection(List.of(), List.of(), List.of(), List.of());
        }

        public SkillsSection normalized() {
            return new SkillsSection(
                cleanList(coreSkills),
                cleanList(professionalSkills),
                languages != null ? languages.stream().map(LanguageItem::normalized).toList() : List.of(),
                skillCategories != null
                    ? skillCategories.stream()
                        .filter(sc -> sc != null && (!clean(sc.category()).isBlank() || !clean(sc.items()).isBlank()))
                        .map(SkillCategory::normalized)
                        .toList()
                    : List.of()
            );
        }
    }

    public record LanguageItem(
        String id,
        String language,
        String proficiency,
        String testName,
        String score
    ) {
        public LanguageItem normalized() {
            return new LanguageItem(
                ensureId(id),
                clean(language),
                clean(proficiency),
                clean(testName),
                clean(score)
            );
        }
    }

    public record ExperienceItem(
        String id,
        String jobTitle,
        String company,
        String employmentType,
        String customEmploymentType,
        String location,
        String startMonth,
        String startYear,
        String endMonth,
        String endYear,
        boolean currentlyWorking,
        List<String> bullets,
        @Schema(description = "Optional italic subtitle / enterprise environments line shown below location", example = "Selected enterprise environments: Ericsson, Novartis, Nokia, Carrefour")
        String contextNote
    ) {
        public ExperienceItem(
            String id, String jobTitle, String company, String employmentType, String customEmploymentType,
            String location, String startMonth, String startYear, String endMonth, String endYear,
            boolean currentlyWorking, List<String> bullets
        ) {
            this(id, jobTitle, company, employmentType, customEmploymentType, location,
                startMonth, startYear, endMonth, endYear, currentlyWorking, bullets, "");
        }

        public ExperienceItem normalized() {
            return new ExperienceItem(
                ensureId(id),
                clean(jobTitle),
                clean(company),
                clean(employmentType),
                clean(customEmploymentType),
                clean(location),
                clean(startMonth),
                clean(startYear),
                clean(endMonth),
                clean(endYear),
                currentlyWorking,
                cleanList(bullets),
                clean(contextNote)
            );
        }
    }

    public record ProjectItem(
        String id,
        String projectName,
        String projectType,
        String role,
        String startMonth,
        String startYear,
        String endMonth,
        String endYear,
        boolean currentlyWorking,
        String summary,
        String whatDidYouDo,
        String result,
        List<String> toolsAndSkills,
        String projectLink,
        List<String> bullets,
        List<String> skillsIdentified
    ) {
        public ProjectItem normalized() {
            return new ProjectItem(
                ensureId(id),
                clean(projectName),
                clean(projectType),
                clean(role),
                clean(startMonth),
                clean(startYear),
                clean(endMonth),
                clean(endYear),
                currentlyWorking,
                clean(summary),
                clean(whatDidYouDo),
                clean(result),
                cleanList(toolsAndSkills),
                clean(projectLink),
                cleanList(bullets),
                cleanList(skillsIdentified)
            );
        }
    }

    public record CareerTarget(
        String targetRole,
        String level,
        List<String> workInterests,
        List<String> opportunityPriorities
    ) {
        public static CareerTarget empty() {
            return new CareerTarget("", "", List.of(), List.of());
        }

        public CareerTarget normalized() {
            return new CareerTarget(
                clean(targetRole),
                clean(level),
                cleanList(workInterests),
                cleanList(opportunityPriorities)
            );
        }
    }

    public record CertificationItem(
        String id,
        String name,
        String issuer,
        String year,
        String credentialUrl
    ) {
        public CertificationItem normalized() {
            return new CertificationItem(
                ensureId(id),
                clean(name),
                clean(issuer),
                clean(year),
                clean(credentialUrl)
            );
        }
    }

    private static String ensureId(String id) {
        return (id != null && !id.isBlank()) ? id.strip() : UUID.randomUUID().toString();
    }

    private static String clean(String value) {
        return value != null ? value.strip() : "";
    }

    private static List<String> cleanList(List<String> items) {
        if (items == null) return List.of();
        return items.stream()
            .filter(s -> s != null && !s.isBlank())
            .map(String::strip)
            .toList();
    }
}
