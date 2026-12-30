package com.opticareer.app.modules.coverletter.domain;

import com.opticareer.app.modules.resume.domain.ResumeChangeLogItem;
import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.modules.resume.domain.ResumeContent.CertificationItem;
import com.opticareer.app.modules.resume.domain.ResumeContent.EducationItem;
import com.opticareer.app.modules.resume.domain.ResumeContent.ExperienceItem;
import com.opticareer.app.modules.resume.domain.ResumeContent.ProjectItem;
import com.opticareer.app.modules.resume.domain.ResumeContent.SkillCategory;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Truth-preserving Cover Letter generator, improver, evidence ranker, and ATS/quality scorer.
 *
 * <p>Guarantees:
 * <ul>
 *   <li>Targets 250–350 words across 3–4 crisp, recruiter-ready paragraphs (fits 1 US Letter page).</li>
 *   <li>References ONLY the concise {@code companyName} — never raw JD or company description blurbs.</li>
 *   <li>Grounds every employer, project, tool, certification, degree, and metric strictly in the
 *       candidate's resume or original cover letter (zero fabrication).</li>
 *   <li>Maps 2–3 concrete JD requirements directly to ranked resume roles, projects, and tools.</li>
 *   <li>Runs {@link CoverLetterTextSanitizer#cleanProseBody} before returning any draft or rewrite.</li>
 * </ul>
 */
@Component
public class CoverLetterGeneratorEngine {

    private static final int MIN_TARGET_WORDS = CoverLetterTemplateCatalog.TARGET_MIN_WORDS; // 250
    private static final int MAX_TARGET_WORDS = CoverLetterTemplateCatalog.TARGET_MAX_WORDS; // 350

    private static final Set<String> STOP_WORDS = Set.of(
        "the", "and", "for", "with", "that", "this", "from", "your", "will", "have", "has", "are",
        "our", "you", "who", "can", "able", "work", "working", "team", "teams", "experience",
        "years", "year", "role", "position", "job", "company", "skills", "required", "preferred",
        "including", "strong", "using", "across", "into", "about", "more", "than", "such", "well",
        "also", "they", "their", "them", "been", "being", "must", "should", "would", "could",
        "help", "make", "need", "needs", "good", "great", "plus", "minimum", "degree", "bachelor",
        "master", "related", "field", "equivalent", "knowledge", "understanding", "ability",
        "familiarity", "proficiency", "hands", "proven", "demonstrated", "excellent", "written",
        "verbal", "communication", "responsibilities", "qualifications", "requirements", "benefits",
        "equal", "opportunity", "employer", "applicant", "applicants", "location", "remote", "hybrid",
        "full", "time", "part", "salary", "based", "california", "global", "shared", "mission",
        "vision", "culture", "values", "build", "building", "manage", "managing", "support"
    );

    private static final List<String> MULTI_WORD_TECH_TERMS = List.of(
        "GitHub Actions", "GitLab CI", "Azure DevOps", "Google Cloud", "Infrastructure as Code",
        "Site Reliability", "Incident Response", "Active Directory", "Windows Server", "Route 53",
        "Auto Scaling", "Load Balancing", "Spring Boot", "REST APIs", "REST API", "Machine Learning",
        "Distributed Systems", "CloudFormation", "Group Policy", "Unit Testing", "Integration Testing",
        "CI/CD", "Node.js", "Next.js", "TCP/IP", "System Design", "Data Pipelines", "Cloud Security",
        "Disaster Recovery", "Access Management", "Network Security", "Performance Tuning",
        "Cost Optimization", "Container Orchestration", "Observability", "Microservices"
    );

    private static final Set<String> KNOWN_TECH_TERMS_LOWER = Set.of(
        "aws", "gcp", "azure", "terraform", "ansible", "pulumi", "cloudformation", "docker",
        "kubernetes", "k8s", "k3s", "helm", "argocd", "jenkins", "github", "gitlab", "git",
        "ci/cd", "linux", "ubuntu", "rhel", "centos", "bash", "shell", "python", "java", "go",
        "golang", "rust", "javascript", "typescript", "react", "angular", "vue", "node.js",
        "next.js", "spring", "fastapi", "django", "flask", "sql", "postgresql", "postgres",
        "mysql", "mongodb", "redis", "elasticsearch", "kafka", "rabbitmq", "graphql", "grpc",
        "rest", "nginx", "apache", "prometheus", "grafana", "datadog", "splunk", "dynatrace",
        "cloudwatch", "ec2", "s3", "iam", "vpc", "eks", "ecs", "rds", "lambda", "alb", "elb",
        "acm", "cloudfront", "dns", "vpn", "ssl", "tls", "ssh", "firewall", "firewalls", "sla",
        "slos", "slo", "sre", "devops", "devsecops", "soc2", "hipaa", "gdpr", "owasp", "rbac",
        "sso", "ldap", "agile", "scrum", "jira", "confluence", "automation", "networking",
        "monitoring", "logging", "security", "compliance", "deployment", "deployments",
        "reliability", "scalability", "troubleshooting", "microservices", "serverless", "etl",
        "airflow", "spark", "snowflake", "bigquery", "tableau", "powerbi", "figma", "cypress",
        "selenium", "junit", "pytest", "maven", "gradle", "npm", "webpack", "vercel", "heroku"
    );

    private static final Pattern WORD_PATTERN = Pattern.compile("[A-Za-z][A-Za-z0-9.+#\\-/]{1,}");
    private static final Pattern METRIC_PATTERN = Pattern.compile("\\b\\d+(?:\\.\\d+)?(?:%|\\+|x|k|m|ms|hrs?|hours?|days?|weeks?|months?|years?)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern YEARS_EXP_PATTERN = Pattern.compile("\\b(\\d{1,2}\\+?)\\s+years?(?:\\s+of)?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern REQUIREMENT_LINE_PATTERN = Pattern.compile(
        "(?i)(?:experience\\s+(?:with|in)|proficien(?:t|cy)\\s+in|hands-on|strong\\s+knowledge|build|design|architect|manage|deploy|automate|maintain|optimize|monitor|collaborate|lead|develop|implement|troubleshoot|configure|secure)"
    );
    private static final Pattern NOISE_LINE_PATTERN = Pattern.compile(
        "(?i)^(?:the\\s+company|about\\s+(?:us|the\\s+company)|company\\s+overview|who\\s+we\\s+are|"
            + "equal\\s+opportunity|benefits|perks|compensation|salary|401\\(k\\)|pay\\s+range|how\\s+to\\s+apply)"
    );

    public record CoverLetterScoreResult(
        int atsScore,
        int wordCount,
        int paragraphCount,
        List<String> matchedKeywords,
        List<String> missingKeywords,
        List<String> suggestions
    ) {}

    public record ImproveOutcome(
        CoverLetterContent improvedContent,
        int scoreBefore,
        int scoreAfter,
        List<ResumeChangeLogItem> changeLog
    ) {}

    private record ScoredBullet(
        String experienceRole,
        String experienceCompany,
        String clause,
        int score,
        List<String> matchedTerms
    ) {}

    private record ScoredProject(
        ProjectItem project,
        String highlightClause,
        int score,
        List<String> matchedTerms
    ) {}

    public String generateBaselineBody(
            CoverLetterContent base,
            ResumeContent resume,
            String targetRole,
            String jobDescription,
            String companyDetails,
            String tone) {
        String explicitCompany = base != null ? base.companyName() : "";
        String fallbackDetails = (companyDetails != null && !companyDetails.isBlank())
            ? companyDetails
            : (base != null ? base.companyDetails() : "");
        String companyName = CoverLetterTextSanitizer.cleanCompanyName(explicitCompany, fallbackDetails);
        String employer = !companyName.isBlank() ? companyName : "your organization";

        String role = CoverLetterTextSanitizer.cleanRoleTitle(targetRole, jobDescription, resume);
        if (role.isBlank()) {
            role = "this engineering role";
        }

        List<String> jdKeywords = extractKeywords(jobDescription, 12);
        List<String> priorityReqs = extractPriorityRequirements(jobDescription, role, fallbackDetails, 3);
        List<String> candidateSkills = extractCandidateSkills(resume);
        List<String> matchedSkills = matchSkillsToJd(candidateSkills, jdKeywords, 6);

        if (resume == null || !hasSubstantiveResumeData(resume)) {
            return buildNoResumeDraft(employer, role, jdKeywords, priorityReqs, tone, fallbackDetails, companyName);
        }

        // Gather & rank verified resume evidence (roles, bullets, projects, certs, education)
        List<ScoredBullet> rankedBullets = rankExperienceBullets(resume, jdKeywords);
        List<ScoredProject> rankedProjects = rankProjects(resume, jdKeywords);
        String yearsPhrase = extractVerifiedYears(resume.summary());
        List<String> certs = extractCertNames(resume, 2);
        String eduHighlight = extractEducationHighlight(resume);

        List<String> paragraphs = new ArrayList<>();

        // --- Paragraph 1: Strong Opening & Verified Alignment (~55–70 words) ---
        String openingVerb = openingSentence(role, employer, tone);
        StringBuilder p1 = new StringBuilder(openingVerb);
        String primarySkills = formatListNatural(matchedSkills.isEmpty() ? candidateSkills.subList(0, Math.min(4, candidateSkills.size())) : matchedSkills.subList(0, Math.min(4, matchedSkills.size())));
        if (!yearsPhrase.isBlank() && !primarySkills.isBlank()) {
            p1.append(" Bringing ").append(yearsPhrase).append(" of experience across ")
                .append(primarySkills).append(", I am eager to help ").append(employer)
                .append(" strengthen reliability, delivery speed, and technical execution.");
        } else if (!primarySkills.isBlank()) {
            p1.append(" With hands-on experience in ").append(primarySkills)
                .append(", I am eager to contribute to ").append(employer)
                .append("'s ").append(focusPhrase(priorityReqs, jdKeywords)).append(".");
        } else {
            p1.append(" My background aligns closely with the practical demands of ")
                .append(focusPhrase(priorityReqs, jdKeywords)).append(" and collaborative cross-functional delivery.");
        }
        paragraphs.add(p1.toString());

        // --- Paragraph 2: Primary Experience Role Mapped to JD Requirement #1 (~85–105 words) ---
        StringBuilder p2 = new StringBuilder();
        Set<String> usedClauses = new HashSet<>();
        if (!rankedBullets.isEmpty()) {
            ScoredBullet top = rankedBullets.get(0);
            String roleCtx = !top.experienceCompany().isBlank()
                ? top.experienceRole() + " at " + top.experienceCompany()
                : top.experienceRole();
            p2.append("In my role as ").append(roleCtx).append(", I ").append(top.clause()).append(".");
            usedClauses.add(top.clause());

            // Pick a second distinct bullet from the SAME role if available
            Optional<ScoredBullet> sameRoleSecond = rankedBullets.stream()
                .skip(1)
                .filter(b -> !usedClauses.contains(b.clause()))
                .filter(b -> b.experienceRole().equalsIgnoreCase(top.experienceRole())
                    && b.experienceCompany().equalsIgnoreCase(top.experienceCompany()))
                .findFirst();
            if (sameRoleSecond.isPresent()) {
                ScoredBullet second = sameRoleSecond.get();
                p2.append(" I also ").append(second.clause()).append(".");
                usedClauses.add(second.clause());
            }

            List<String> reqLinkTerms = !top.matchedTerms().isEmpty()
                ? top.matchedTerms()
                : (matchedSkills.size() >= 2 ? matchedSkills.subList(0, 2) : List.of());
            if (!reqLinkTerms.isEmpty()) {
                p2.append(" This work directly aligns with your focus on ")
                    .append(formatListNatural(limit(reqLinkTerms, 3)))
                    .append(", preparing me to contribute quickly while maintaining dependable production standards.");
            } else {
                p2.append(" That experience taught me to turn complex operational needs into dependable, maintainable outcomes with clear ownership across teams.");
            }
        } else if (resume.experience() != null && !resume.experience().isEmpty()) {
            ExperienceItem latest = resume.experience().get(0);
            String roleName = !clean(latest.jobTitle()).isBlank() ? clean(latest.jobTitle()) : "engineer";
            String co = !clean(latest.company()).isBlank() ? " at " + clean(latest.company()) : "";
            p2.append("Most recently, as ").append(roleName).append(co)
                .append(", I supported core technical delivery across ")
                .append(!primarySkills.isBlank() ? primarySkills : "production systems")
                .append(", partnering with stakeholders to improve day-to-day stability and operational clarity.");
        }
        if (!p2.isEmpty()) {
            paragraphs.add(p2.toString());
        }

        // --- Paragraph 3: Project / Secondary Role + Certs & Education Mapped to JD Requirements #2–3 (~75–100 words) ---
        StringBuilder p3 = new StringBuilder();
        if (!rankedProjects.isEmpty()) {
            ScoredProject sp = rankedProjects.get(0);
            ProjectItem proj = sp.project();
            List<String> tools = limit(proj.toolsAndSkills(), 4);
            p3.append("Beyond my day-to-day roles, I applied ")
                .append(!tools.isEmpty() ? formatListNatural(tools) : (!primarySkills.isBlank() ? primarySkills : "these core technologies"))
                .append(" in ").append(proj.projectName()).append(", where I ")
                .append(sp.highlightClause()).append(".");
        } else {
            // Look for a distinct second experience role
            Optional<ScoredBullet> otherRole = rankedBullets.stream()
                .filter(b -> !usedClauses.contains(b.clause()))
                .filter(b -> rankedBullets.isEmpty()
                    || !b.experienceCompany().equalsIgnoreCase(rankedBullets.get(0).experienceCompany())
                    || !b.experienceRole().equalsIgnoreCase(rankedBullets.get(0).experienceRole()))
                .findFirst();
            if (otherRole.isPresent()) {
                ScoredBullet ob = otherRole.get();
                String ctx = !ob.experienceCompany().isBlank()
                    ? ob.experienceRole() + " at " + ob.experienceCompany()
                    : ob.experienceRole();
                p3.append("Earlier, as ").append(ctx).append(", I ").append(ob.clause()).append(".");
                usedClauses.add(ob.clause());
                if (!ob.matchedTerms().isEmpty()) {
                    p3.append(" That hands-on foundation in ").append(formatListNatural(limit(ob.matchedTerms(), 3)))
                        .append(" reinforces my ability to address your role's technical priorities from day one.");
                }
            } else {
                // Unused additional bullet from primary role
                Optional<ScoredBullet> extraBullet = rankedBullets.stream()
                    .filter(b -> !usedClauses.contains(b.clause()))
                    .findFirst();
                if (extraBullet.isPresent()) {
                    p3.append("In addition, I ").append(extraBullet.get().clause()).append(".");
                    usedClauses.add(extraBullet.get().clause());
                }
            }
        }

        // Add concise verified certifications / degree if present
        if (!certs.isEmpty() && !eduHighlight.isBlank()) {
            if (!p3.isEmpty()) p3.append(" ");
            p3.append("I complement this practical record with ")
                .append(formatListNatural(certs)).append(" credentials and a ").append(eduHighlight).append(".");
        } else if (!certs.isEmpty()) {
            if (!p3.isEmpty()) p3.append(" ");
            p3.append("My hands-on delivery is backed by ").append(formatListNatural(certs))
                .append(" certification").append(certs.size() > 1 ? "s" : "").append(".");
        } else if (!eduHighlight.isBlank()) {
            if (!p3.isEmpty()) p3.append(" ");
            p3.append("My academic background includes a ").append(eduHighlight).append(", grounding my practical work in strong fundamentals.");
        }

        if (!p3.isEmpty()) {
            paragraphs.add(p3.toString());
        }

        // Ensure body lands comfortably in 250–350 words using ONLY verified extra resume evidence
        if (countTotalWords(paragraphs) < MIN_TARGET_WORDS) {
            enrichWithVerifiedEvidence(paragraphs, rankedBullets, rankedProjects, usedClauses, matchedSkills, candidateSkills, employer);
        }

        // --- Paragraph 4: Closing & Call to Action (~45–60 words) ---
        String closingFocus = !matchedSkills.isEmpty()
            ? formatListNatural(limit(matchedSkills, 3))
            : focusPhrase(priorityReqs, jdKeywords);
        String p4 = "I am excited about the opportunity to bring my background in " + closingFocus
            + " to " + employer + " and contribute to the reliability and long-term success of your team. "
            + "Thank you for your time and consideration. I would welcome the chance to discuss how my experience aligns with the "
            + role + " role.";
        paragraphs.add(p4);

        // Trim cleanly down to <= 350 words if over budget
        trimToWordBudget(paragraphs, MAX_TARGET_WORDS);

        String assembled = String.join("\n\n", paragraphs);
        return CoverLetterTextSanitizer.cleanProseBody(assembled, fallbackDetails, companyName);
    }

    public ImproveOutcome improveOldLetter(
            CoverLetterContent oldContent,
            ResumeContent optionalResume,
            String targetRole,
            String jobDescription,
            String companyDetails,
            String tone) {
        CoverLetterContent rawNormalized = oldContent != null ? oldContent : CoverLetterContent.empty();
        // Score BEFORE cleanup so UI reflects honest improvement delta
        int scoreBefore = scoreCoverLetter(rawNormalized, targetRole, jobDescription).atsScore();

        String rawCompanySource = !clean(companyDetails).isBlank() ? clean(companyDetails) : rawNormalized.companyDetails();
        String cleanCompany = CoverLetterTextSanitizer.cleanCompanyName(rawNormalized.companyName(), rawCompanySource);
        String cleanAddress = CoverLetterTextSanitizer.cleanCompanyAddress(rawNormalized.companyAddress(), rawCompanySource, cleanCompany);
        String cleanDetails = CoverLetterTextSanitizer.cleanCompanyDetails(cleanCompany, cleanAddress, rawCompanySource);
        String employer = !cleanCompany.isBlank() ? cleanCompany : "your organization";
        String role = CoverLetterTextSanitizer.cleanRoleTitle(targetRole, jobDescription, optionalResume);
        if (role.isBlank()) role = "this position";

        List<ResumeChangeLogItem> changes = new ArrayList<>();
        String originalBody = rawNormalized.coverBody() == null ? "" : rawNormalized.coverBody();
        boolean hadArtifacts = CoverLetterTextSanitizer.hasFormattingArtifacts(originalBody);

        // Replace weak clichés before running full cleanup pass
        String updatedBody = originalBody
            .replaceAll("(?i)\\bto whom it may concern[,:]?\\s*", "")
            .replaceAll("(?i)\\bi hope this (?:email|letter|message) finds you well\\.?\\s*", "")
            .replaceAll("(?i)\\bi am writing this letter to apply\\b", "I am eager to apply")
            .replaceAll("(?i)\\bplease find attached my resume\\b", "My resume outlines my relevant experience and accomplishments")
            .replaceAll("(?i)\\battached please find my resume\\b", "My resume details my relevant experience and accomplishments")
            .replaceAll("(?i)\\bi think i would be a good fit\\b", "My background aligns closely with your team's priorities")
            .replaceAll("(?i)\\bi believe i would be a good fit\\b", "My background aligns closely with your team's priorities")
            .replaceAll("(?i)\\bthank you for reading\\b", "Thank you for your time and consideration");

        if (!updatedBody.equals(originalBody)) {
            changes.add(new ResumeChangeLogItem("TONE", "Elevated tone", "Replaced generic filler phrasing with confident, recruiter-ready language.", "", ""));
        }

        updatedBody = CoverLetterTextSanitizer.cleanProseBody(updatedBody, rawCompanySource, cleanCompany);
        if (hadArtifacts) {
            changes.add(new ResumeChangeLogItem("CLEANUP", "Removed formatting artifacts", "Stripped bullet symbols, leaked company blurbs, and fixed broken punctuation.", "", ""));
        }

        int cleanedWords = CoverLetterTextSanitizer.countWords(updatedBody);
        List<String> jdKeywords = extractKeywords(jobDescription, 12);

        if (cleanedWords == 0) {
            updatedBody = generateBaselineBody(
                rawNormalized.withCompany(cleanCompany, cleanAddress, cleanDetails),
                optionalResume, role, jobDescription, rawCompanySource, tone
            );
            changes.add(new ResumeChangeLogItem("BODY", "Drafted structured cover letter", "Created a focused 3–4 paragraph letter (250–350 words) tailored to the target role.", "", ""));
        } else if (cleanedWords < 180) {
            if (optionalResume != null && hasSubstantiveResumeData(optionalResume)) {
                updatedBody = generateBaselineBody(
                    rawNormalized.withCompany(cleanCompany, cleanAddress, cleanDetails),
                    optionalResume, role, jobDescription, rawCompanySource, tone
                );
                changes.add(new ResumeChangeLogItem("STRUCTURE", "Expanded with verified resume evidence", "Rebuilt short draft into 3–4 crisp paragraphs (250–350 words) grounded in your resume.", "", ""));
            } else {
                // Keep user's verified prose from old letter and add clean opening/closing framing without fabricating skills
                List<String> paras = splitParagraphs(updatedBody);
                List<String> rebuilt = new ArrayList<>();
                rebuilt.add(openingSentence(role, employer, tone)
                    + " I bring relevant practical experience and a disciplined focus on delivering dependable outcomes for " + employer + ".");
                rebuilt.addAll(paras);
                rebuilt.add("I would welcome the opportunity to discuss how my background aligns with the " + role
                    + " role at " + employer + ". Thank you for your time and consideration, and I look forward to speaking with you.");
                updatedBody = CoverLetterTextSanitizer.cleanProseBody(String.join("\n\n", rebuilt), rawCompanySource, cleanCompany);
                changes.add(new ResumeChangeLogItem("STRUCTURE", "Structured executive paragraphs", "Organized your draft into crisp opening, evidence, and closing paragraphs while keeping claims truthful.", "", ""));
            }
        } else {
            // Substantive existing letter: ONLY weave in verified skills from optional resume (never invent missing JD skills!)
            if (optionalResume != null && !jdKeywords.isEmpty()) {
                List<String> candidateSkills = extractCandidateSkills(optionalResume);
                List<String> verifiedMatches = matchSkillsToJd(candidateSkills, jdKeywords, 6);
                String bodyLower = updatedBody.toLowerCase(Locale.ROOT);
                List<String> missingVerified = verifiedMatches.stream()
                    .filter(s -> !bodyLower.contains(s.toLowerCase(Locale.ROOT)))
                    .limit(4)
                    .toList();
                if (!missingVerified.isEmpty() && CoverLetterTextSanitizer.countWords(updatedBody) <= 325) {
                    List<String> paras = new ArrayList<>(splitParagraphs(updatedBody));
                    String addition = "My verified hands-on experience with " + formatListNatural(missingVerified)
                        + " further equips me to contribute to " + employer + "'s priorities in the " + role + " role.";
                    if (paras.size() >= 3) {
                        int targetIdx = paras.size() - 2;
                        paras.set(targetIdx, paras.get(targetIdx) + " " + addition);
                    } else {
                        paras.add(addition);
                    }
                    updatedBody = CoverLetterTextSanitizer.cleanProseBody(String.join("\n\n", paras), rawCompanySource, cleanCompany);
                    changes.add(new ResumeChangeLogItem("KEYWORDS", "Added verified resume keywords", "Wove verified resume skills matching the JD: " + String.join(", ", missingVerified) + ".", "", ""));
                }
            }
            // Gently trim if overly long (> 370 words) to stay comfortably 1 page
            if (CoverLetterTextSanitizer.countWords(updatedBody) > 370) {
                List<String> paras = new ArrayList<>(splitParagraphs(updatedBody));
                trimToWordBudget(paras, MAX_TARGET_WORDS);
                updatedBody = String.join("\n\n", paras);
                changes.add(new ResumeChangeLogItem("CONCISE", "Tightened to 1-page target", "Condensed overly long paragraphs toward the 250–350 word target for 1-page readability.", "", ""));
            }
        }

        String oldSal = rawNormalized.salutation() == null ? "" : rawNormalized.salutation();
        String newSal = CoverLetterTextSanitizer.cleanSalutation(oldSal, rawNormalized.recipient());
        if (oldSal.toLowerCase(Locale.ROOT).contains("whom it may concern")) {
            changes.add(new ResumeChangeLogItem("SALUTATION", "Personalized salutation", "Updated impersonal salutation to '" + newSal + "'.", oldSal, newSal));
        }

        CoverLetterContent improved = new CoverLetterContent(
            rawNormalized.fullName(),
            rawNormalized.email(),
            rawNormalized.phone(),
            rawNormalized.location(),
            rawNormalized.linkedinUrl(),
            rawNormalized.date(),
            rawNormalized.recipient(),
            cleanDetails,
            newSal,
            updatedBody,
            rawNormalized.closing(),
            cleanCompany,
            cleanAddress
        ).normalized();

        int scoreAfter = scoreCoverLetter(improved, targetRole, jobDescription).atsScore();
        if (changes.isEmpty()) {
            changes.add(new ResumeChangeLogItem("POLISH", "Normalized formatting", "Polished paragraph flow, header structure, and punctuation.", "", ""));
        }
        return new ImproveOutcome(improved, scoreBefore, scoreAfter, changes);
    }

    public CoverLetterScoreResult scoreCoverLetter(CoverLetterContent rawContent, String targetRole, String jobDescription) {
        String rawBody = rawContent != null && rawContent.coverBody() != null ? rawContent.coverBody() : "";
        String rawSalutation = rawContent != null && rawContent.salutation() != null ? rawContent.salutation() : "";
        String rawCompany = rawContent != null && rawContent.companyDetails() != null ? rawContent.companyDetails() : "";
        CoverLetterContent c = rawContent != null ? rawContent.normalized() : CoverLetterContent.empty();

        int score = 0;
        List<String> suggestions = new ArrayList<>();

        // 1. Contact completeness (20 pts)
        int contactPts = 0;
        if (!c.fullName().isBlank()) contactPts += 6; else suggestions.add("Add your full name in the header.");
        if (!c.email().isBlank()) contactPts += 5; else suggestions.add("Include a professional email address.");
        if (!c.phone().isBlank()) contactPts += 4;
        if (!c.location().isBlank()) contactPts += 3;
        if (!c.linkedinUrl().isBlank()) contactPts += 2;
        score += contactPts;

        // 2. Recipient & clean company personalization (15 pts)
        int recipientPts = 0;
        if (!c.recipient().isBlank()) recipientPts += 5;
        if (!c.resolvedCompanyName().isBlank()) {
            recipientPts += 7;
        } else {
            suggestions.add("Add a clean companyName (e.g., 'Faraday Future') to personalize your letter.");
        }
        if (!rawSalutation.isBlank() && !rawSalutation.toLowerCase(Locale.ROOT).contains("whom it may concern")) {
            recipientPts += 3;
        }
        score += recipientPts;

        // 3. Body structure, 250–350 word target & formatting cleanliness (30 pts)
        List<String> paragraphs = c.bodyParagraphs();
        int wordCount = CoverLetterTextSanitizer.countWords(rawBody);
        int structurePts = 0;
        if (wordCount >= MIN_TARGET_WORDS && wordCount <= MAX_TARGET_WORDS) {
            structurePts += 20;
        } else if (wordCount >= 180 && wordCount <= 420) {
            structurePts += 16;
            suggestions.add(wordCount < MIN_TARGET_WORDS
                ? "Expand your letter slightly to 250–350 words for stronger recruiter impact."
                : "Tighten your letter toward 250–350 words so it fits cleanly on 1 page.");
        } else if (wordCount >= 100) {
            structurePts += 12;
            suggestions.add(wordCount < 180
                ? "Expand your cover letter body to 250–350 words with specific resume achievements."
                : "Tighten your cover letter below 350 words for concise 1-page readability.");
        } else if (wordCount > 0) {
            structurePts += 6;
            suggestions.add("Write 3–4 focused paragraphs (250–350 words) connecting your achievements to the role.");
        } else {
            suggestions.add("Write or generate your cover letter body.");
        }

        if (paragraphs.size() >= 3 && paragraphs.size() <= 4) {
            structurePts += 10;
        } else if (paragraphs.size() == 5) {
            structurePts += 7;
        } else if (!paragraphs.isEmpty()) {
            structurePts += 5;
            suggestions.add("Structure your letter into 3–4 crisp paragraphs (opening, evidence, closing).");
        }

        // Penalize formatting artifacts or leaked raw company description prefixes
        if (CoverLetterTextSanitizer.hasFormattingArtifacts(rawBody)) {
            structurePts = Math.max(0, structurePts - 8);
            suggestions.add("Remove bullet symbols, broken punctuation, or raw company descriptions from the body text.");
        }
        if (rawCompany.toLowerCase(Locale.ROOT).startsWith("the company:")) {
            suggestions.add("Provide a concise companyName separately instead of a 'The Company:' blurb.");
        }
        score += structurePts;

        // 4. JD Keyword alignment (35 pts)
        List<String> jdKeywords = extractKeywords(
            (clean(targetRole) + " " + clean(jobDescription)).strip(),
            12
        );
        List<String> matched = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        String combinedLower = (rawBody + " " + c.resolvedCompanyName()).toLowerCase(Locale.ROOT);

        for (String kw : jdKeywords) {
            if (combinedLower.contains(kw.toLowerCase(Locale.ROOT))) {
                matched.add(kw);
            } else {
                missing.add(kw);
            }
        }

        if (jdKeywords.isEmpty()) {
            score += wordCount >= 120 ? 25 : (wordCount > 0 ? 12 : 0);
        } else {
            double ratio = (double) matched.size() / jdKeywords.size();
            score += (int) Math.round(Math.min(1.0, ratio * 1.25) * 35);
            if (!missing.isEmpty()) {
                suggestions.add("If accurate to your background, weave in relevant JD keywords: "
                    + String.join(", ", limit(missing, 4)) + ".");
            }
        }

        int bounded = Math.max(0, Math.min(100, score));
        return new CoverLetterScoreResult(bounded, wordCount, paragraphs.size(), matched, missing, suggestions);
    }

    /**
     * Extracts prioritized technical & domain keywords from a job description, preferring multi-word
     * technical phrases first and filtering out boilerplate/company-blurb noise.
     */
    public List<String> extractKeywords(String text, int limit) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        // Strip leading "The Company:" / "About Us:" noise lines
        StringBuilder filtered = new StringBuilder();
        for (String line : text.split("\\R")) {
            String l = line.strip();
            if (!l.isBlank() && !NOISE_LINE_PATTERN.matcher(l).find()) {
                filtered.append(l).append('\n');
            }
        }
        String source = !filtered.isEmpty() ? filtered.toString() : text;
        String lowerSource = source.toLowerCase(Locale.ROOT);

        LinkedHashMap<String, Integer> scored = new LinkedHashMap<>();

        // Multi-word technical phrases first (high signal)
        for (String phrase : MULTI_WORD_TECH_TERMS) {
            if (lowerSource.contains(phrase.toLowerCase(Locale.ROOT))) {
                scored.put(phrase, 10);
            }
        }

        // Single-token keywords (prioritize known tech terms heavily)
        Matcher m = WORD_PATTERN.matcher(source);
        Map<String, String> canonicalCase = new HashMap<>();
        while (m.find()) {
            String token = m.group().replaceAll("[.,;:!?]+$", "");
            String lower = token.toLowerCase(Locale.ROOT);
            if (lower.length() < 2 || STOP_WORDS.contains(lower)) continue;
            if (lower.length() == 2 && !KNOWN_TECH_TERMS_LOWER.contains(lower)) continue;

            // Avoid double-counting words already covered by a multi-word phrase
            String key = canonicalCase.computeIfAbsent(lower, k -> token);
            int weight = KNOWN_TECH_TERMS_LOWER.contains(lower) ? 5 : 1;
            scored.merge(key, weight, Integer::sum);
        }

        return scored.entrySet().stream()
            .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
            .limit(limit)
            .map(Map.Entry::getKey)
            .toList();
    }

    /**
     * Extracts 2–5 concrete JD requirement statements/areas for mapping to resume achievements
     * (used by both the deterministic generator and the AI prompt builder).
     */
    public List<String> extractPriorityRequirements(String jobDescription, String targetRole, String rawCompanyDetails, int limit) {
        List<String> reqs = new ArrayList<>();
        if (jobDescription != null && !jobDescription.isBlank()) {
            String rawBlurb = rawCompanyDetails == null ? "" : rawCompanyDetails.strip();
            for (String line : jobDescription.replace("\r\n", "\n").split("\\R")) {
                String cleaned = CoverLetterTextSanitizer.stripBulletArtifacts(line).strip();
                if (cleaned.length() < 15 || cleaned.length() > 190) continue;
                if (NOISE_LINE_PATTERN.matcher(cleaned).find()) continue;
                if (!rawBlurb.isBlank() && rawBlurb.length() >= 40
                    && cleaned.toLowerCase(Locale.ROOT).contains(rawBlurb.substring(0, Math.min(40, rawBlurb.length())).toLowerCase(Locale.ROOT))) {
                    continue;
                }
                if (REQUIREMENT_LINE_PATTERN.matcher(cleaned).find()) {
                    reqs.add(CoverLetterTextSanitizer.truncateAtWord(cleaned.replaceAll("[.;:]+$", ""), 115));
                    if (reqs.size() >= limit) return reqs;
                }
            }
        }
        if (reqs.isEmpty()) {
            List<String> kws = extractKeywords(jobDescription, 6);
            if (!kws.isEmpty()) {
                reqs.add("Hands-on proficiency with " + formatListNatural(limit(kws, 3)));
                if (kws.size() > 3) {
                    reqs.add("Delivering reliable outcomes across " + formatListNatural(kws.subList(3, Math.min(6, kws.size()))));
                }
            } else if (targetRole != null && !targetRole.isBlank()) {
                reqs.add("Core execution and technical ownership for the " + targetRole + " role");
            }
        }
        return limit(reqs, limit);
    }

    /**
     * Produces a compact, clean, non-redundant text digest of the candidate's verified resume
     * for LLM prompting — far cleaner and higher-signal than raw JSON dumps.
     */
    public String buildStructuredResumeDigest(ResumeContent resume, List<String> jdKeywords) {
        if (resume == null || !hasSubstantiveResumeData(resume)) {
            return "No resume provided. Do NOT fabricate any employers, roles, projects, degrees, certifications, metrics, or tools.";
        }
        StringBuilder sb = new StringBuilder(1800);
        if (resume.contact() != null && !clean(resume.contact().targetRoleTitle()).isBlank()) {
            sb.append("Headline: ").append(clean(resume.contact().targetRoleTitle())).append('\n');
        }
        if (!clean(resume.summary()).isBlank()) {
            sb.append("Summary: ").append(CoverLetterTextSanitizer.truncateAtWord(clean(resume.summary()), 360)).append('\n');
        }

        List<String> skills = extractCandidateSkills(resume);
        if (!skills.isEmpty()) {
            sb.append("Verified Skills: ").append(String.join(", ", limit(skills, 30))).append('\n');
        }

        if (resume.experience() != null && !resume.experience().isEmpty()) {
            sb.append("Experience:\n");
            for (ExperienceItem exp : limit(resume.experience(), 4)) {
                String title = clean(exp.jobTitle());
                String company = clean(exp.company());
                String dates = formatCompactDateRange(exp.startYear(), exp.endYear(), exp.currentlyWorking());
                sb.append("- ").append(title);
                if (!company.isBlank()) sb.append(" at ").append(company);
                if (!dates.isBlank()) sb.append(" (").append(dates).append(')');
                sb.append('\n');
                if (exp.bullets() != null) {
                    exp.bullets().stream()
                        .map(CoverLetterTextSanitizer::bulletToClause)
                        .filter(c -> !c.isBlank())
                        .limit(4)
                        .forEach(c -> sb.append("  * ").append(c).append('\n'));
                }
            }
        }

        if (resume.projects() != null && !resume.projects().isEmpty()) {
            sb.append("Projects:\n");
            for (ProjectItem proj : limit(resume.projects(), 3)) {
                if (clean(proj.projectName()).isBlank()) continue;
                sb.append("- ").append(clean(proj.projectName()));
                if (proj.toolsAndSkills() != null && !proj.toolsAndSkills().isEmpty()) {
                    sb.append(" [").append(String.join(", ", limit(proj.toolsAndSkills(), 6))).append(']');
                }
                sb.append('\n');
                String detail = bestProjectClause(proj);
                if (!detail.isBlank()) {
                    sb.append("  * ").append(detail).append('\n');
                }
            }
        }

        List<String> certs = extractCertNames(resume, 5);
        if (!certs.isEmpty()) {
            sb.append("Certifications: ").append(String.join("; ", certs)).append('\n');
        }
        String edu = extractEducationHighlight(resume);
        if (!edu.isBlank()) {
            sb.append("Education: ").append(edu).append('\n');
        }
        return sb.toString().strip();
    }

    // --- Internal Helpers ---

    private String buildNoResumeDraft(
            String employer, String role, List<String> jdKeywords,
            List<String> priorityReqs, String tone, String rawCompanyDetails, String companyName) {
        String kwPhrase = !jdKeywords.isEmpty() ? formatListNatural(limit(jdKeywords, 4)) : "the core responsibilities outlined in the job description";
        String focus = focusPhrase(priorityReqs, jdKeywords);

        String p1 = openingSentence(role, employer, tone)
            + " The opportunity to contribute to " + employer + "'s work in " + focus
            + " strongly aligns with the direction of my career, and I am eager to bring focus, ownership, and steady execution to your team.";

        String p2 = "Throughout my background, I have concentrated on solving practical problems, collaborating clearly with cross-functional partners, "
            + "and delivering dependable results in fast-moving environments. I approach technical and operational challenges methodically, "
            + "documenting key decisions clearly so teams can move faster with confidence and fewer surprises.";

        String p3 = "What draws me most to the " + role + " position at " + employer + " is the emphasis on " + kwPhrase
            + ". I take pride in quickly absorbing new systems, prioritizing high-impact work, and communicating progress transparently across stakeholders "
            + "to keep projects moving smoothly toward measurable outcomes.";

        String p4 = "Thank you for considering my application for the " + role + " role at " + employer
            + ". I would welcome the opportunity to share more about my relevant background and discuss how I can support your team's upcoming priorities.";

        return CoverLetterTextSanitizer.cleanProseBody(String.join("\n\n", List.of(p1, p2, p3, p4)), rawCompanyDetails, companyName);
    }

    private List<ScoredBullet> rankExperienceBullets(ResumeContent resume, List<String> jdKeywords) {
        if (resume == null || resume.experience() == null || resume.experience().isEmpty()) {
            return List.of();
        }
        List<ScoredBullet> result = new ArrayList<>();
        List<String> jdLower = jdKeywords.stream().map(k -> k.toLowerCase(Locale.ROOT)).toList();

        for (int i = 0; i < resume.experience().size(); i++) {
            ExperienceItem exp = resume.experience().get(i);
            if (exp.bullets() == null) continue;
            String role = !clean(exp.jobTitle()).isBlank() ? clean(exp.jobTitle()) : "my previous role";
            String company = clean(exp.company());
            int recencyBonus = Math.max(0, 3 - i);

            for (String rawBullet : exp.bullets()) {
                String clause = CoverLetterTextSanitizer.bulletToClause(rawBullet);
                if (clause.isBlank() || clause.split("\\s+").length < 5) continue;
                String clauseLower = clause.toLowerCase(Locale.ROOT);
                List<String> matchedTerms = new ArrayList<>();
                for (int k = 0; k < jdKeywords.size(); k++) {
                    if (clauseLower.contains(jdLower.get(k))) {
                        matchedTerms.add(jdKeywords.get(k));
                    }
                }
                int metricBonus = METRIC_PATTERN.matcher(clause).find() ? 4 : 0;
                int score = (matchedTerms.size() * 5) + metricBonus + recencyBonus;
                result.add(new ScoredBullet(role, company, clause, score, matchedTerms));
            }
        }
        result.sort((a, b) -> Integer.compare(b.score(), a.score()));
        return result;
    }

    private List<ScoredProject> rankProjects(ResumeContent resume, List<String> jdKeywords) {
        if (resume == null || resume.projects() == null || resume.projects().isEmpty()) {
            return List.of();
        }
        List<ScoredProject> scored = new ArrayList<>();
        List<String> jdLower = jdKeywords.stream().map(k -> k.toLowerCase(Locale.ROOT)).toList();

        for (ProjectItem proj : resume.projects()) {
            if (clean(proj.projectName()).isBlank()) continue;
            String clause = bestProjectClause(proj);
            if (clause.isBlank()) continue;
            String searchBlob = (proj.projectName() + " " + clause + " "
                + (proj.toolsAndSkills() != null ? String.join(" ", proj.toolsAndSkills()) : "")).toLowerCase(Locale.ROOT);
            List<String> matchedTerms = new ArrayList<>();
            for (int k = 0; k < jdKeywords.size(); k++) {
                if (searchBlob.contains(jdLower.get(k))) {
                    matchedTerms.add(jdKeywords.get(k));
                }
            }
            int metricBonus = METRIC_PATTERN.matcher(clause).find() ? 3 : 0;
            int score = (matchedTerms.size() * 4) + metricBonus + (proj.toolsAndSkills() != null && !proj.toolsAndSkills().isEmpty() ? 2 : 0);
            scored.add(new ScoredProject(proj, clause, score, matchedTerms));
        }
        scored.sort((a, b) -> Integer.compare(b.score(), a.score()));
        return scored;
    }

    private void enrichWithVerifiedEvidence(
            List<String> paragraphs,
            List<ScoredBullet> rankedBullets,
            List<ScoredProject> rankedProjects,
            Set<String> usedClauses,
            List<String> matchedSkills,
            List<String> candidateSkills,
            String employer) {
        int insertIdx = paragraphs.size() >= 3 ? paragraphs.size() - 1 : paragraphs.size() - 1;
        StringBuilder extra = new StringBuilder();

        for (ScoredBullet b : rankedBullets) {
            if (countTotalWords(paragraphs) + CoverLetterTextSanitizer.countWords(extra.toString()) >= MIN_TARGET_WORDS) {
                break;
            }
            if (usedClauses.contains(b.clause())) continue;
            extra.append(extra.isEmpty() ? "I also " : " Additionally, I ").append(b.clause()).append(".");
            usedClauses.add(b.clause());
        }

        if (countTotalWords(paragraphs) + CoverLetterTextSanitizer.countWords(extra.toString()) < MIN_TARGET_WORDS
            && rankedProjects.size() > 1) {
            ScoredProject secondProj = rankedProjects.get(1);
            extra.append(extra.isEmpty() ? "" : " ")
                .append("Similarly, on ").append(secondProj.project().projectName())
                .append(", I ").append(secondProj.highlightClause()).append(".");
        }

        if (countTotalWords(paragraphs) + CoverLetterTextSanitizer.countWords(extra.toString()) < MIN_TARGET_WORDS) {
            List<String> extraSkills = new ArrayList<>();
            for (String s : candidateSkills) {
                if (extraSkills.size() < 5 && !matchedSkills.contains(s)) {
                    extraSkills.add(s);
                }
            }
            if (!extraSkills.isEmpty()) {
                extra.append(extra.isEmpty() ? "" : " ")
                    .append("Alongside these accomplishments, my broader technical toolkit includes ")
                    .append(formatListNatural(extraSkills))
                    .append(", which helps me collaborate smoothly with engineering, infrastructure, and product stakeholders at ")
                    .append(employer).append(".");
            }
        }

        if (!extra.isEmpty()) {
            paragraphs.set(insertIdx, paragraphs.get(insertIdx) + " " + extra.toString().strip());
        }
    }

    private static void trimToWordBudget(List<String> paragraphs, int maxWords) {
        while (countTotalWords(paragraphs) > maxWords) {
            // Find the longest middle paragraph and drop its last sentence cleanly (never drop below 2 sentences in a middle para)
            int longestIdx = -1;
            int longestWords = 0;
            for (int i = 1; i < paragraphs.size() - 1; i++) {
                String[] sentences = paragraphs.get(i).split("(?<=[.!?])\\s+(?=[A-Z])");
                if (sentences.length > 2) {
                    int wc = CoverLetterTextSanitizer.countWords(paragraphs.get(i));
                    if (wc > longestWords) {
                        longestWords = wc;
                        longestIdx = i;
                    }
                }
            }
            if (longestIdx < 0) {
                // If only opening/closing remain long, drop last sentence from any paragraph with > 2 sentences
                for (int i = 0; i < paragraphs.size(); i++) {
                    String[] sentences = paragraphs.get(i).split("(?<=[.!?])\\s+(?=[A-Z])");
                    if (sentences.length > 2) {
                        longestIdx = i;
                        break;
                    }
                }
            }
            if (longestIdx < 0) break;
            String[] sentences = paragraphs.get(longestIdx).split("(?<=[.!?])\\s+(?=[A-Z])");
            if (sentences.length <= 2) break;
            paragraphs.set(longestIdx, String.join(" ", Arrays.copyOf(sentences, sentences.length - 1)).strip());
        }
    }

    private static String bestProjectClause(ProjectItem proj) {
        if (proj.result() != null && !proj.result().isBlank()) {
            String c = CoverLetterTextSanitizer.bulletToClause(proj.result());
            if (!c.isBlank()) return c;
        }
        if (proj.bullets() != null) {
            for (String b : proj.bullets()) {
                String c = CoverLetterTextSanitizer.bulletToClause(b);
                if (!c.isBlank()) return c;
            }
        }
        if (proj.whatDidYouDo() != null && !proj.whatDidYouDo().isBlank()) {
            String c = CoverLetterTextSanitizer.bulletToClause(proj.whatDidYouDo());
            if (!c.isBlank()) return c;
        }
        if (proj.summary() != null && !proj.summary().isBlank()) {
            String c = CoverLetterTextSanitizer.bulletToClause(proj.summary());
            if (!c.isBlank()) return c;
        }
        return "";
    }

    private static List<String> extractCandidateSkills(ResumeContent resume) {
        if (resume == null || resume.skills() == null) return List.of();
        LinkedHashSet<String> skills = new LinkedHashSet<>();
        if (resume.skills().coreSkills() != null) {
            for (String s : resume.skills().coreSkills()) {
                String clean = CoverLetterTextSanitizer.stripBulletArtifacts(s);
                if (!clean.isBlank() && clean.length() <= 40) skills.add(clean);
            }
        }
        if (resume.skills().skillCategories() != null) {
            for (SkillCategory sc : resume.skills().skillCategories()) {
                if (sc.items() == null) continue;
                for (String item : sc.items().split("[,;]")) {
                    String clean = CoverLetterTextSanitizer.stripBulletArtifacts(item)
                        .replaceFirst("^[A-Za-z0-9 &/]+:\\s*", "").strip();
                    if (!clean.isBlank() && clean.length() <= 36) skills.add(clean);
                }
            }
        }
        if (resume.projects() != null) {
            for (ProjectItem p : resume.projects()) {
                if (p.toolsAndSkills() != null) {
                    for (String t : p.toolsAndSkills()) {
                        String clean = CoverLetterTextSanitizer.stripBulletArtifacts(t);
                        if (!clean.isBlank() && clean.length() <= 32) skills.add(clean);
                    }
                }
            }
        }
        return new ArrayList<>(skills);
    }

    private static List<String> matchSkillsToJd(List<String> candidateSkills, List<String> jdKeywords, int limit) {
        List<String> matched = new ArrayList<>();
        Set<String> jdLower = new HashSet<>();
        jdKeywords.forEach(k -> jdLower.add(k.toLowerCase(Locale.ROOT)));
        for (String skill : candidateSkills) {
            String sl = skill.toLowerCase(Locale.ROOT);
            boolean hits = jdLower.contains(sl) || jdLower.stream().anyMatch(j -> j.length() >= 3 && (sl.contains(j) || j.contains(sl)));
            if (hits && !matched.contains(skill)) {
                matched.add(skill);
                if (matched.size() >= limit) return matched;
            }
        }
        return matched;
    }

    private static List<String> extractCertNames(ResumeContent resume, int limit) {
        if (resume == null || resume.certifications() == null) return List.of();
        List<String> certs = new ArrayList<>();
        for (CertificationItem c : resume.certifications()) {
            String name = CoverLetterTextSanitizer.stripBulletArtifacts(c.name());
            if (!name.isBlank()) {
                certs.add(name);
                if (certs.size() >= limit) break;
            }
        }
        return certs;
    }

    private static String extractEducationHighlight(ResumeContent resume) {
        if (resume == null || resume.education() == null || resume.education().isEmpty()) return "";
        EducationItem ed = resume.education().get(0);
        String deg = clean(ed.degree());
        if (deg.isBlank()) return "";
        String field = clean(ed.fieldOfStudy());
        String inst = clean(ed.institution());
        StringBuilder sb = new StringBuilder(deg);
        if (!field.isBlank() && !deg.toLowerCase(Locale.ROOT).contains(field.toLowerCase(Locale.ROOT))) {
            sb.append(" in ").append(field);
        }
        if (!inst.isBlank()) {
            sb.append(" from ").append(inst);
        }
        return sb.toString();
    }

    private static String extractVerifiedYears(String summary) {
        if (summary == null || summary.isBlank()) return "";
        Matcher m = YEARS_EXP_PATTERN.matcher(summary);
        return m.find() ? m.group(1) + " years" : "";
    }

    private static boolean hasSubstantiveResumeData(ResumeContent resume) {
        if (resume == null) return false;
        boolean hasExp = resume.experience() != null && !resume.experience().isEmpty();
        boolean hasProj = resume.projects() != null && !resume.projects().isEmpty();
        boolean hasSkills = !extractCandidateSkills(resume).isEmpty();
        boolean hasSummary = !clean(resume.summary()).isBlank();
        return hasExp || hasProj || hasSkills || hasSummary;
    }

    private static String openingSentence(String role, String employer, String tone) {
        String t = tone == null ? "PROFESSIONAL" : tone.strip().toUpperCase(Locale.ROOT);
        return switch (t) {
            case "EXECUTIVE" -> "I am writing to express my strong interest in the " + role + " position at " + employer + ".";
            case "CONFIDENT" -> "I am eager to bring my proven technical execution to the " + role + " role at " + employer + ".";
            case "ENTHUSIASTIC" -> "I am thrilled to apply for the " + role + " position at " + employer + ".";
            default -> "I am pleased to apply for the " + role + " position at " + employer + ".";
        };
    }

    private static String focusPhrase(List<String> priorityReqs, List<String> jdKeywords) {
        if (!jdKeywords.isEmpty()) {
            return formatListNatural(limit(jdKeywords, 3));
        }
        if (!priorityReqs.isEmpty()) {
            return CoverLetterTextSanitizer.truncateAtWord(priorityReqs.get(0), 60).toLowerCase(Locale.ROOT);
        }
        return "key engineering initiatives";
    }

    private static List<String> splitParagraphs(String body) {
        if (body == null || body.isBlank()) return List.of();
        return Arrays.stream(body.replace("\r\n", "\n").split("\\n\\s*\\n"))
            .map(String::strip)
            .filter(s -> !s.isBlank())
            .toList();
    }

    private static int countTotalWords(List<String> paragraphs) {
        int sum = 0;
        for (String p : paragraphs) sum += CoverLetterTextSanitizer.countWords(p);
        return sum;
    }

    private static String formatListNatural(List<String> items) {
        if (items == null || items.isEmpty()) return "";
        if (items.size() == 1) return items.get(0);
        if (items.size() == 2) return items.get(0) + " and " + items.get(1);
        return String.join(", ", items.subList(0, items.size() - 1)) + ", and " + items.get(items.size() - 1);
    }

    private static String formatCompactDateRange(String startYear, String endYear, boolean current) {
        String s = clean(startYear);
        String e = current ? "Present" : clean(endYear);
        if (s.isBlank()) return e;
        if (e.isBlank()) return s;
        return s + "\u2013" + e;
    }

    private static <T> List<T> limit(List<T> items, int max) {
        if (items == null || items.isEmpty()) return List.of();
        return items.size() <= max ? items : items.subList(0, max);
    }

    private static String clean(String v) {
        return v == null ? "" : v.strip();
    }
}
