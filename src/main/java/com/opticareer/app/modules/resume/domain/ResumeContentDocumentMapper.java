package com.opticareer.app.modules.resume.domain;

import com.opticareer.app.modules.analysis.domain.ParsedDocument;
import com.opticareer.app.modules.analysis.domain.PdfLayoutMetadata;
import com.opticareer.app.modules.analysis.domain.ResumeSection;
import com.opticareer.app.modules.analysis.parsing.TextAnalyzer;
import com.opticareer.app.modules.analysis.scoring.DomainKeywordDictionary;
import com.opticareer.app.modules.resume.domain.ResumeContent.*;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Bidirectional adapter between structured {@link ResumeContent} JSONB data and
 * {@link ParsedDocument} so both live builder drafts and uploaded PDF/DOCX resumes
 * share deterministic ATS scoring and Quick Tailor structured extraction.
 */
@Component
public class ResumeContentDocumentMapper {

    private static final Pattern EMAIL_PATTERN = Pattern.compile("[a-zA-Z0-9._%+\\-]+@[a-zA-Z0-9.\\-]+\\.[a-zA-Z]{2,}");
    private static final Pattern PHONE_PATTERN = Pattern.compile("(?:\\+?\\d{1,3}[\\s.-]?)?(?:\\(\\d{3}\\)|\\d{3})[\\s.-]?\\d{3}[\\s.-]?\\d{4}");
    private static final Pattern LINKEDIN_PATTERN = Pattern.compile("(?i)(?:https?://)?(?:www\\.)?linkedin\\.com/in/[a-zA-Z0-9_%\\-]+/?");
    private static final Pattern GITHUB_PATTERN = Pattern.compile("(?i)(?:https?://)?(?:www\\.)?(?:github\\.com/[a-zA-Z0-9_.\\-]+(?:/[a-zA-Z0-9_.\\-]+)?|gitlab\\.com/[a-zA-Z0-9_.\\-]+)");
    private static final Pattern URL_PATTERN = Pattern.compile("(?i)(?:https?://)?(?:www\\.)?[a-z0-9][a-z0-9-]{1,30}\\.(?:dev|io|co|me|com|org|net)(?:/[^\\s|•,;]+)?");
    private static final Pattern DATE_RANGE_PATTERN = Pattern.compile(
        "(?i)((?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\\.?\\s*\\d{4}|(?:19|20)\\d{2})\\s*(?:[-–—to]+\\s*)((?:jan|feb|mar|apr|may|jun|jul|aug|sep|sept|oct|nov|dec)[a-z]*\\.?\\s*\\d{4}|present|current|now|(?:19|20)\\d{2})"
    );
    private static final Pattern DEGREE_PATTERN = Pattern.compile("(?i)\\b(b\\.s\\.?|b\\.sc\\.?|bachelor|m\\.s\\.?|m\\.sc\\.?|master|m\\.b\\.a|mba|ph\\.d|phd|associate|b\\.tech|m\\.tech|b\\.e\\.?|diploma|certificate)\\b");
    private static final Pattern GPA_PATTERN = Pattern.compile("(?i)gpa\\s*[:\\-]?\\s*(\\d\\.\\d{1,2})(?:\\s*/\\s*(\\d\\.\\d{1,2}))?");
    private static final Pattern BULLET_PREFIX_PATTERN = Pattern.compile("^\\s*(?:[•●○▪▫■□‣⁃\\-*]|\\d+[.)])\\s+");

    private static final Set<String> SOFT_SKILLS = Set.of(
        "leadership", "communication", "teamwork", "collaboration", "problem solving",
        "agile", "scrum", "mentoring", "stakeholder management", "project management",
        "time management", "analytical thinking", "cross-functional", "presentation"
    );

    public ParsedDocument toParsedDocument(ResumeContent rawContent) {
        ResumeContent content = rawContent != null ? rawContent.normalized() : ResumeContent.empty();
        Map<ResumeSection, String> sections = new EnumMap<>(ResumeSection.class);
        List<String> allBullets = new ArrayList<>();
        StringBuilder fullText = new StringBuilder();

        // 1. Contact header
        String contactBlock = renderContactText(content.contact());
        if (!contactBlock.isBlank()) {
            sections.put(ResumeSection.CONTACT, contactBlock);
            fullText.append(contactBlock).append("\n\n");
        }

        // 2. Summary
        if (!content.summary().isBlank()) {
            sections.put(ResumeSection.SUMMARY, content.summary());
            fullText.append("PROFESSIONAL SUMMARY\n").append(content.summary()).append("\n\n");
        }

        // 3. Experience
        if (!content.experience().isEmpty()) {
            StringBuilder exp = new StringBuilder();
            for (ExperienceItem item : content.experience()) {
                if (item.jobTitle().isBlank() && item.company().isBlank()) continue;
                exp.append(item.jobTitle());
                if (!item.company().isBlank()) exp.append(" | ").append(item.company());
                String dates = formatDates(item.startMonth(), item.startYear(), item.endMonth(), item.endYear(), item.currentlyWorking());
                if (!dates.isBlank()) exp.append(" | ").append(dates);
                if (!item.location().isBlank()) exp.append(" | ").append(item.location());
                exp.append("\n");
                for (String b : item.bullets()) {
                    if (!b.isBlank()) {
                        exp.append("• ").append(b).append("\n");
                        allBullets.add(b);
                    }
                }
            }
            if (!exp.isEmpty()) {
                sections.put(ResumeSection.EXPERIENCE, exp.toString().strip());
                fullText.append("WORK EXPERIENCE\n").append(exp).append("\n");
            }
        }

        // 4. Projects
        if (!content.projects().isEmpty()) {
            StringBuilder proj = new StringBuilder();
            for (ProjectItem p : content.projects()) {
                if (p.projectName().isBlank()) continue;
                proj.append(p.projectName());
                if (!p.role().isBlank()) proj.append(" — ").append(p.role());
                String dates = formatDates(p.startMonth(), p.startYear(), p.endMonth(), p.endYear(), p.currentlyWorking());
                if (!dates.isBlank()) proj.append(" (").append(dates).append(")");
                proj.append("\n");
                if (!p.summary().isBlank()) proj.append(p.summary()).append("\n");
                for (String b : p.bullets()) {
                    if (!b.isBlank()) {
                        proj.append("• ").append(b).append("\n");
                        allBullets.add(b);
                    }
                }
            }
            if (!proj.isEmpty()) {
                sections.put(ResumeSection.PROJECTS, proj.toString().strip());
                fullText.append("PROJECTS\n").append(proj).append("\n");
            }
        }

        // 5. Skills & Languages
        LinkedHashSet<String> combinedSkills = new LinkedHashSet<>();
        if (content.skills().skillCategories() != null) {
            for (SkillCategory sc : content.skills().skillCategories()) {
                if (!sc.items().isBlank()) {
                    for (String tok : sc.items().split("[,;|]")) {
                        String clean = tok.strip();
                        if (!clean.isEmpty()) combinedSkills.add(clean);
                    }
                }
            }
        }
        combinedSkills.addAll(content.skills().coreSkills());
        combinedSkills.addAll(content.skills().professionalSkills());
        if (!combinedSkills.isEmpty()) {
            String skillStr = String.join(", ", combinedSkills);
            sections.put(ResumeSection.SKILLS, skillStr);
            fullText.append("TECHNICAL SKILLS\n");
            if (!content.skills().skillCategories().isEmpty()) {
                for (SkillCategory sc : content.skills().skillCategories()) {
                    if (!sc.category().isBlank() || !sc.items().isBlank()) {
                        fullText.append(sc.category()).append(": ").append(sc.items()).append("\n");
                    }
                }
                fullText.append("\n");
            } else {
                fullText.append(skillStr).append("\n\n");
            }
        }
        if (!content.skills().languages().isEmpty()) {
            String langStr = content.skills().languages().stream()
                .filter(l -> !l.language().isBlank())
                .map(l -> l.language() + (!l.proficiency().isBlank() ? " (" + l.proficiency() + ")" : ""))
                .collect(Collectors.joining(", "));
            if (!langStr.isBlank()) {
                sections.put(ResumeSection.LANGUAGES, langStr);
                fullText.append("LANGUAGES\n").append(langStr).append("\n\n");
            }
        }

        // 6. Education
        if (!content.education().isEmpty()) {
            StringBuilder edu = new StringBuilder();
            for (EducationItem ed : content.education()) {
                if (ed.degree().isBlank() && ed.institution().isBlank()) continue;
                edu.append(ed.degree());
                if (!ed.fieldOfStudy().isBlank()) edu.append(" in ").append(ed.fieldOfStudy());
                if (!ed.institution().isBlank()) edu.append(" | ").append(ed.institution());
                String dates = formatDates(ed.startMonth(), ed.startYear(), ed.endMonth(), ed.endYear(), ed.currentlyStudying());
                if (!dates.isBlank()) edu.append(" | ").append(dates);
                if (!ed.gpa().isBlank()) edu.append(" | GPA: ").append(ed.gpa());
                edu.append("\n");
                if (!ed.relevantCoursework().isEmpty()) {
                    edu.append("Coursework: ").append(String.join(", ", ed.relevantCoursework())).append("\n");
                }
                for (String a : ed.achievements()) {
                    if (!a.isBlank()) {
                        edu.append("• ").append(a).append("\n");
                        allBullets.add(a);
                    }
                }
            }
            if (!edu.isEmpty()) {
                sections.put(ResumeSection.EDUCATION, edu.toString().strip());
                fullText.append("EDUCATION\n").append(edu).append("\n");
            }
        }

        // 7. Certifications
        if (!content.certifications().isEmpty()) {
            String certs = content.certifications().stream()
                .filter(c -> !c.name().isBlank())
                .map(c -> c.name()
                    + (!c.issuer().isBlank() ? " - " + c.issuer() : "")
                    + (!c.year().isBlank() ? " (" + c.year() + ")" : ""))
                .collect(Collectors.joining("\n"));
            if (!certs.isBlank()) {
                sections.put(ResumeSection.CERTIFICATIONS, certs);
                fullText.append("CERTIFICATIONS\n").append(certs).append("\n");
            }
        }

        // 8. Professional Training
        if (content.professionalTraining() != null && !content.professionalTraining().isEmpty()) {
            fullText.append("PROFESSIONAL TRAINING\n")
                .append(String.join(" • ", content.professionalTraining()))
                .append("\n");
        }

        List<String> urls = new ArrayList<>();
        if (!content.contact().linkedinUrl().isBlank()) urls.add(content.contact().linkedinUrl());
        if (!content.contact().githubOrPortfolio().isBlank()) urls.add(content.contact().githubOrPortfolio());
        if (!content.contact().websiteUrl().isBlank()) urls.add(content.contact().websiteUrl());

        PdfLayoutMetadata syntheticLayout = new PdfLayoutMetadata(
            Set.of("Helvetica", "Helvetica-Bold"),
            10f,
            18f,
            0,
            0,
            urls,
            0.0
        );

        String rendered = fullText.toString().strip();
        int approxPages = Math.max(1, (int) Math.ceil(rendered.length() / 2800.0));
        return new ParsedDocument(rendered, sections, allBullets, approxPages, false, "builder-1.0", 1L, syntheticLayout);
    }

    /**
     * Parses raw text and section boundaries extracted by DocumentParserService into structured
     * {@link ResumeContent} so uploaded PDF/DOCX resumes enter Quick Tailor and Build From Scratch cleanly.
     */
    public ResumeContent fromParsedDocument(ParsedDocument doc, String overrideTargetRole) {
        if (doc == null || doc.rawText() == null || doc.rawText().isBlank()) {
            return ResumeContent.empty();
        }
        Contact contact = extractContact(doc, overrideTargetRole);
        String summary = extractSummary(doc);
        List<ExperienceItem> experience = extractExperience(doc.sections().get(ResumeSection.EXPERIENCE));
        List<ProjectItem> projects = extractProjects(doc.sections().get(ResumeSection.PROJECTS));
        List<EducationItem> education = extractEducation(doc.sections().get(ResumeSection.EDUCATION));
        List<CertificationItem> certifications = extractCertifications(doc.sections().get(ResumeSection.CERTIFICATIONS));
        SkillsSection skills = extractSkills(doc);

        String targetRole = (overrideTargetRole != null && !overrideTargetRole.isBlank())
            ? overrideTargetRole.strip()
            : contact.targetRoleTitle();

        return new ResumeContent(
            contact,
            summary,
            education,
            skills,
            experience,
            projects,
            new CareerTarget(targetRole, inferExperienceLevel(experience, education), List.of(), List.of()),
            certifications,
            List.of()
        ).normalized();
    }

    private Contact extractContact(ParsedDocument doc, String overrideTargetRole) {
        String contactSection = doc.sections().getOrDefault(ResumeSection.CONTACT, "");
        String topBlock = !contactSection.isBlank()
            ? contactSection
            : Arrays.stream(doc.rawText().split("\\R")).limit(10).collect(Collectors.joining("\n"));

        String searchPool = topBlock + "\n" + String.join(" ", doc.layoutMetadata().annotationUrls());

        String email = firstMatch(EMAIL_PATTERN, searchPool);
        String phone = firstMatch(PHONE_PATTERN, topBlock);
        String linkedin = firstMatch(LINKEDIN_PATTERN, searchPool);
        String github = firstMatch(GITHUB_PATTERN, searchPool);

        String website = "";
        Matcher um = URL_PATTERN.matcher(searchPool);
        while (um.find()) {
            String candidate = um.group();
            if (!candidate.toLowerCase(Locale.ROOT).contains("linkedin.com")
                && !candidate.toLowerCase(Locale.ROOT).contains("github.com")
                && !candidate.equalsIgnoreCase(email)) {
                website = candidate;
                break;
            }
        }

        String fullName = "";
        String headline = overrideTargetRole != null ? overrideTargetRole.strip() : "";
        String city = "";
        String state = "";
        String country = "";

        List<String> lines = Arrays.stream(topBlock.split("\\R"))
            .map(String::strip)
            .filter(s -> !s.isBlank())
            .toList();

        for (String line : lines) {
            boolean hasMeta = EMAIL_PATTERN.matcher(line).find()
                || PHONE_PATTERN.matcher(line).find()
                || LINKEDIN_PATTERN.matcher(line).find()
                || GITHUB_PATTERN.matcher(line).find()
                || line.contains("@");
            if (fullName.isBlank() && !hasMeta && line.split("\\s+").length <= 5 && line.length() <= 60) {
                fullName = line.replaceAll("[,|•]+$", "").strip();
                continue;
            }
            if (headline.isBlank() && !fullName.isBlank() && !hasMeta && !line.contains(",") && line.length() <= 70) {
                headline = line;
                continue;
            }
            if (city.isBlank()) {
                Matcher loc = Pattern.compile("([A-Z][a-zA-Z .]{1,25}),\\s*([A-Z]{2}|[A-Z][a-zA-Z ]{2,20})(?:,\\s*([A-Z][a-zA-Z ]{2,20}))?").matcher(line);
                if (loc.find() && !line.toLowerCase(Locale.ROOT).contains("university")) {
                    city = loc.group(1).strip();
                    state = loc.group(2).strip();
                    if (loc.group(3) != null) country = loc.group(3).strip();
                }
            }
        }

        return new Contact(
            fullName,
            headline,
            email,
            phone,
            city,
            state,
            "",
            country,
            github,
            linkedin,
            website
        );
    }

    private String extractSummary(ParsedDocument doc) {
        String s = doc.sections().get(ResumeSection.SUMMARY);
        if (s == null || s.isBlank()) {
            s = doc.sections().get(ResumeSection.OBJECTIVE);
        }
        if (s == null || s.isBlank()) {
            return "";
        }
        return Arrays.stream(s.split("\\R"))
            .map(line -> BULLET_PREFIX_PATTERN.matcher(line).replaceFirst("").strip())
            .filter(line -> !line.isBlank())
            .collect(Collectors.joining(" "));
    }

    private SkillsSection extractSkills(ParsedDocument doc) {
        String skillText = doc.sections().getOrDefault(ResumeSection.SKILLS, "");
        LinkedHashSet<String> core = new LinkedHashSet<>();
        LinkedHashSet<String> professional = new LinkedHashSet<>();

        for (String line : skillText.split("\\R")) {
            String cleanLine = BULLET_PREFIX_PATTERN.matcher(line).replaceFirst("").strip();
            int colon = cleanLine.indexOf(':');
            if (colon > 0 && colon < 35) {
                cleanLine = cleanLine.substring(colon + 1);
            }
            for (String token : cleanLine.split("[,;|•·/]")) {
                String item = token.strip();
                if (item.isEmpty() || item.length() > 45) continue;
                if (SOFT_SKILLS.contains(item.toLowerCase(Locale.ROOT))) {
                    professional.add(item);
                } else {
                    core.add(item);
                }
            }
        }

        // Supplement with canonical detected keywords if Skills section was sparse
        if (core.size() < 5) {
            String domain = DomainKeywordDictionary.detectDomain(doc.rawText());
            Set<String> domainKws = DomainKeywordDictionary.DOMAIN_KEYWORDS.getOrDefault(domain, Set.of());
            for (String kw : TextAnalyzer.extractKeywords(doc.rawText(), skillText, domainKws, 12)) {
                if (SOFT_SKILLS.contains(kw.toLowerCase(Locale.ROOT))) {
                    professional.add(kw);
                } else {
                    core.add(kw);
                }
            }
        }

        List<LanguageItem> languages = new ArrayList<>();
        String langText = doc.sections().getOrDefault(ResumeSection.LANGUAGES, "");
        for (String line : langText.split("\\R")) {
            for (String part : line.split("[,;|]")) {
                String clean = BULLET_PREFIX_PATTERN.matcher(part).replaceFirst("").strip();
                if (clean.isBlank()) continue;
                String langName = clean.replaceAll("\\(.*?\\)", "").split("[-–—:]")[0].strip();
                String prof = "";
                Matcher paren = Pattern.compile("\\(([^)]+)\\)").matcher(clean);
                if (paren.find()) prof = paren.group(1).strip();
                else if (clean.contains("-")) prof = clean.substring(clean.indexOf('-') + 1).strip();
                if (!langName.isBlank() && langName.length() <= 35) {
                    languages.add(new LanguageItem(null, langName, prof, "", ""));
                }
            }
        }

        return new SkillsSection(new ArrayList<>(core), new ArrayList<>(professional), languages);
    }

    private List<ExperienceItem> extractExperience(String sectionText) {
        if (sectionText == null || sectionText.isBlank()) return List.of();

        List<ExperienceItem> items = new ArrayList<>();
        String currentTitle = "";
        String currentCompany = "";
        String currentLocation = "";
        String[] currentDates = new String[]{"", "", "", "", "false"};
        List<String> currentBullets = new ArrayList<>();

        for (String rawLine : sectionText.split("\\R")) {
            String line = rawLine.strip();
            if (line.isBlank() || isRunningHeaderOrFooter(line)) continue;

            boolean isBullet = BULLET_PREFIX_PATTERN.matcher(rawLine).find();
            if (isBullet) {
                String bullet = BULLET_PREFIX_PATTERN.matcher(rawLine).replaceFirst("").strip();
                if (!bullet.isBlank() && !isRunningHeaderOrFooter(bullet)) currentBullets.add(bullet);
                continue;
            }

            Matcher dm = DATE_RANGE_PATTERN.matcher(line);
            boolean looksLikeHeader = dm.find() || (line.contains("|") && line.length() < 120);
            if (looksLikeHeader) {
                if (!currentTitle.isBlank() || !currentCompany.isBlank() || !currentBullets.isEmpty()) {
                    items.add(new ExperienceItem(
                        null, currentTitle, currentCompany, "", "", currentLocation,
                        currentDates[0], currentDates[1], currentDates[2], currentDates[3],
                        Boolean.parseBoolean(currentDates[4]), new ArrayList<>(currentBullets)
                    ));
                    currentBullets.clear();
                }

                String headerWithoutDates = line;
                if (dm.reset().find()) {
                    currentDates = splitDateRange(dm.group(1), dm.group(2));
                    headerWithoutDates = (line.substring(0, dm.start()) + " " + line.substring(dm.end()))
                        .replaceAll("^[|\\-–—,\\s]+|[|\\-–—,\\s]+$", "");
                } else {
                    currentDates = new String[]{"", "", "", "", "false"};
                }

                String[] parts = headerWithoutDates.split("\\s*(?:\\||—|–|\\s-@?\\s|@)\\s*");
                currentTitle = parts.length > 0 ? parts[0].strip() : headerWithoutDates.strip();
                currentCompany = parts.length > 1 ? parts[1].strip() : "";
                currentLocation = parts.length > 2 ? parts[2].strip() : "";
            } else if (!currentTitle.isBlank() && currentCompany.isBlank() && line.length() < 80) {
                currentCompany = line;
            } else if (!currentTitle.isBlank() && !currentCompany.isBlank() && ((currentCompany.contains("(") && !currentCompany.contains(")") && line.contains(")")) || (currentCompany.endsWith("(") && line.contains(")")))) {
                // Continuation of wrapped company name, e.g. "QUBEE (Augere" + "Wireless Broadband Bangladesh Ltd.)"
                currentCompany = (currentCompany + " " + line).strip();
            } else if (!currentTitle.isBlank() && currentLocation.isBlank() && currentBullets.isEmpty() && isProbableLocation(line)) {
                currentLocation = line;
            } else if (!currentTitle.isBlank()) {
                currentBullets.add(line);
            } else {
                currentTitle = line;
            }
        }

        if (!currentTitle.isBlank() || !currentCompany.isBlank() || !currentBullets.isEmpty()) {
            items.add(new ExperienceItem(
                null, currentTitle, currentCompany, "", "", currentLocation,
                currentDates[0], currentDates[1], currentDates[2], currentDates[3],
                Boolean.parseBoolean(currentDates[4]), currentBullets
            ));
        }

        return items;
    }

    private List<EducationItem> extractEducation(String sectionText) {
        if (sectionText == null || sectionText.isBlank()) return List.of();
        List<EducationItem> items = new ArrayList<>();

        EducationBuilder current = null;
        for (String rawLine : sectionText.split("\\R")) {
            String line = rawLine.strip();
            if (line.isBlank()) continue;

            if (line.toLowerCase(Locale.ROOT).startsWith("coursework:")) {
                if (current == null) current = new EducationBuilder();
                String csv = line.substring(line.indexOf(':') + 1);
                for (String c : csv.split("[,;|]")) {
                    if (!c.isBlank()) current.coursework.add(c.strip());
                }
                continue;
            }

            if (BULLET_PREFIX_PATTERN.matcher(rawLine).find()) {
                if (current == null) current = new EducationBuilder();
                current.achievements.add(BULLET_PREFIX_PATTERN.matcher(rawLine).replaceFirst("").strip());
                continue;
            }

            Matcher gm = GPA_PATTERN.matcher(line);
            if (gm.find() && current != null && current.gpa.isBlank()) {
                current.gpa = gm.group(1);
                current.gpaScale = gm.group(2) != null ? gm.group(2) : "4.0";
                line = (line.substring(0, gm.start()) + " " + line.substring(gm.end())).strip();
                if (line.isBlank()) continue;
            }

            boolean isDegreeOrSchool = DEGREE_PATTERN.matcher(line).find()
                || line.toLowerCase(Locale.ROOT).contains("university")
                || line.toLowerCase(Locale.ROOT).contains("college")
                || line.toLowerCase(Locale.ROOT).contains("institute");

            if (isDegreeOrSchool) {
                if (current != null && (!current.degree.isBlank() || !current.institution.isBlank())) {
                    if (DEGREE_PATTERN.matcher(line).find() || !current.degree.isBlank()) {
                        items.add(current.build());
                        current = new EducationBuilder();
                    }
                } else if (current == null) {
                    current = new EducationBuilder();
                }

                Matcher dm = DATE_RANGE_PATTERN.matcher(line);
                if (dm.find()) {
                    String[] d = splitDateRange(dm.group(1), dm.group(2));
                    current.startMonth = d[0];
                    current.startYear = d[1];
                    current.endMonth = d[2];
                    current.endYear = d[3];
                    current.currentlyStudying = Boolean.parseBoolean(d[4]);
                    line = (line.substring(0, dm.start()) + " " + line.substring(dm.end())).strip();
                }

                String[] parts = line.split("\\s*(?:\\||—|–)\\s*");
                for (String part : parts) {
                    String p = part.strip();
                    if (p.isBlank()) continue;
                    if (DEGREE_PATTERN.matcher(p).find() && current.degree.isBlank()) {
                        current.degree = p;
                    } else if (current.institution.isBlank()) {
                        current.institution = p;
                    }
                }
            } else if (current != null && current.institution.isBlank()) {
                current.institution = line.replaceAll("[|]+", "").strip();
            }
        }

        if (current != null && (!current.degree.isBlank() || !current.institution.isBlank())) {
            items.add(current.build());
        }

        return items;
    }

    private List<ProjectItem> extractProjects(String sectionText) {
        if (sectionText == null || sectionText.isBlank()) return List.of();
        List<ProjectItem> items = new ArrayList<>();
        String name = "";
        String role = "";
        List<String> tools = new ArrayList<>();
        List<String> bullets = new ArrayList<>();

        for (String rawLine : sectionText.split("\\R")) {
            String line = rawLine.strip();
            if (line.isBlank()) continue;

            if (BULLET_PREFIX_PATTERN.matcher(rawLine).find()) {
                bullets.add(BULLET_PREFIX_PATTERN.matcher(rawLine).replaceFirst("").strip());
            } else if (line.contains("|") || line.contains("—") || name.isBlank()) {
                if (!name.isBlank()) {
                    items.add(new ProjectItem(
                        null, name, "Personal Project", role, "", "", "", "", false,
                        "", "", "", new ArrayList<>(tools), "", new ArrayList<>(bullets), List.of()
                    ));
                    bullets.clear();
                    tools.clear();
                }
                String[] parts = line.split("\\s*(?:\\||—)\\s*", 2);
                name = parts[0].strip();
                role = parts.length > 1 ? parts[1].strip() : "";
            } else {
                bullets.add(line);
            }
        }
        if (!name.isBlank()) {
            items.add(new ProjectItem(
                null, name, "Personal Project", role, "", "", "", "", false,
                "", "", "", tools, "", bullets, List.of()
            ));
        }
        return items;
    }

    private List<CertificationItem> extractCertifications(String sectionText) {
        if (sectionText == null || sectionText.isBlank()) return List.of();
        List<CertificationItem> certs = new ArrayList<>();
        for (String rawLine : sectionText.split("\\R")) {
            String line = BULLET_PREFIX_PATTERN.matcher(rawLine).replaceFirst("").strip();
            if (line.isBlank()) continue;
            String year = "";
            Matcher ym = Pattern.compile("\\b(20\\d{2}|19\\d{2})\\b").matcher(line);
            if (ym.find()) {
                year = ym.group(1);
                line = line.replace("(" + year + ")", "").replace(year, "").strip();
            }
            String[] parts = line.split("\\s*(?:-|–|\\|)\\s*", 2);
            certs.add(new CertificationItem(
                null,
                parts[0].strip(),
                parts.length > 1 ? parts[1].strip() : "",
                year,
                ""
            ));
        }
        return certs;
    }

    private String renderContactText(Contact c) {
        StringBuilder sb = new StringBuilder();
        if (!c.fullName().isBlank()) sb.append(c.fullName()).append("\n");
        if (!c.targetRoleTitle().isBlank()) sb.append(c.targetRoleTitle()).append("\n");
        List<String> meta = new ArrayList<>();
        if (!c.email().isBlank()) meta.add(c.email());
        if (!c.phone().isBlank()) meta.add(c.phone());
        String loc = formatLocation(c);
        if (!loc.isBlank()) meta.add(loc);
        if (!c.linkedinUrl().isBlank()) meta.add(c.linkedinUrl());
        if (!c.githubOrPortfolio().isBlank()) meta.add(c.githubOrPortfolio());
        if (!c.websiteUrl().isBlank()) meta.add(c.websiteUrl());
        if (!meta.isEmpty()) sb.append(String.join(" | ", meta));
        return sb.toString().strip();
    }

    private String inferExperienceLevel(List<ExperienceItem> experience, List<EducationItem> education) {
        if (experience.size() >= 3) return "Mid-Senior";
        if (!experience.isEmpty()) return "Entry-Level / Junior";
        if (!education.isEmpty()) return "Student / New Grad";
        return "Entry-Level";
    }

    private static String[] splitDateRange(String startRaw, String endRaw) {
        String[] start = splitMonthYear(startRaw);
        boolean current = endRaw != null && endRaw.toLowerCase(Locale.ROOT).matches("present|current|now");
        String[] end = current ? new String[]{"Present", ""} : splitMonthYear(endRaw);
        return new String[]{start[0], start[1], end[0], end[1], String.valueOf(current)};
    }

    private static boolean isRunningHeaderOrFooter(String line) {
        if (line == null || line.isBlank()) return false;
        String t = line.strip();
        // Matches page numbers like "1", "2", "Page 1 of 2", "- 1 -"
        if (t.matches("^(?:page\\s+)?\\d+(?:\\s+(?:of|/)\\s+\\d+)?$") || t.matches("^[-–—]\\s*\\d+\\s*[-–—]$")) {
            return true;
        }
        // Matches running headers/footers e.g. "Md. Emran Hossain | DevOps & Cloud Infrastructure Resume | 1"
        if (t.toLowerCase(Locale.ROOT).contains("resume") && t.contains("|") && t.matches(".*\\|\\s*\\d+$")) {
            return true;
        }
        return false;
    }

    private static boolean isProbableLocation(String line) {
        if (line == null || line.isBlank() || line.length() > 60) return false;
        String t = line.strip();
        if (t.startsWith("•") || t.startsWith("-") || t.startsWith("*")) return false;
        // Contains comma (e.g. "Dhaka, Bangladesh", "San Francisco, CA") and starts with letter
        return (t.contains(",") || t.matches("^[A-Za-z\\s]+$"))
            && t.split("\\s+").length <= 5
            && !t.toLowerCase(Locale.ROOT).contains("experience")
            && !t.toLowerCase(Locale.ROOT).contains("responsibilities")
            && !t.toLowerCase(Locale.ROOT).contains("environment");
    }

    private static String[] splitMonthYear(String token) {
        if (token == null || token.isBlank()) return new String[]{"", ""};
        String[] parts = token.strip().split("\\s+");
        if (parts.length == 2) return new String[]{parts[0], parts[1]};
        if (parts[0].matches("\\d{4}")) return new String[]{"", parts[0]};
        return new String[]{parts[0], ""};
    }

    private static String formatDates(String sm, String sy, String em, String ey, boolean current) {
        String start = (sm + " " + sy).strip();
        String end = current ? "Present" : (em + " " + ey).strip();
        if (start.isBlank() && end.isBlank()) return "";
        if (start.isBlank()) return end;
        if (end.isBlank()) return start;
        return start + " – " + end;
    }

    public static String formatLocation(Contact c) {
        List<String> parts = new ArrayList<>();
        if (!c.city().isBlank()) parts.add(c.city());
        if (!c.state().isBlank()) parts.add(c.state());
        if (parts.isEmpty() && !c.country().isBlank()) parts.add(c.country());
        return String.join(", ", parts);
    }

    private static String firstMatch(Pattern p, String text) {
        if (text == null || text.isBlank()) return "";
        Matcher m = p.matcher(text);
        return m.find() ? m.group().strip() : "";
    }

    private static final class EducationBuilder {
        String degree = "";
        String institution = "";
        String startMonth = "";
        String startYear = "";
        String endMonth = "";
        String endYear = "";
        boolean currentlyStudying = false;
        String gpa = "";
        String gpaScale = "";
        List<String> coursework = new ArrayList<>();
        List<String> achievements = new ArrayList<>();

        EducationItem build() {
            return new EducationItem(
                null, currentlyStudying ? "Currently studying" : "Completed",
                degree, institution, "", "", "", "", "",
                startMonth, startYear, endMonth, endYear, currentlyStudying,
                gpa, gpaScale, coursework, "", "", achievements
            );
        }
    }
}
