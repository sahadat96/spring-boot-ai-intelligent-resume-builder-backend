package com.opticareer.app.modules.resume.rendering;

import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.modules.resume.domain.ResumeContent.*;
import com.opticareer.app.modules.resume.domain.ResumeContentDocumentMapper;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.TemplateDefinition;
import java.awt.Color;
import java.util.*;

/**
 * Shared formatting, categorization, and layout helpers shared between PDF and DOCX resume renderers
 * to ensure 1-to-1 structural fidelity across all curated templates.
 */
public final class ExportFormattingHelper {

    private static final Set<String> CLOUD_TERMS = Set.of("aws", "azure", "gcp", "ec2", "s3", "iam", "vpc", "route 53", "cloudwatch", "cloudfront", "alb", "elb", "lambda", "eks");
    private static final Set<String> IAC_CONTAINERS = Set.of("terraform", "ansible", "cloudformation", "pulumi", "docker", "kubernetes", "k3s", "helm", "argocd");
    private static final Set<String> CICD_DEV = Set.of("git", "github", "gitlab", "jenkins", "github actions", "gitlab ci", "ci/cd", "java", "python", "go", "bash", "spring boot", "typescript", "react", "node.js", "sql", "postgresql", "redis");
    private static final Set<String> SYSTEMS_NET = Set.of("linux", "windows server", "active directory", "group policy", "tcp/ip", "dns", "vpn", "nginx", "firewalls", "load balancing", "sre", "prometheus", "grafana");

    private ExportFormattingHelper() {}

    public static List<String> contactLineTokens(Contact c) {
        List<String> tokens = new ArrayList<>();
        String loc = ResumeContentDocumentMapper.formatLocation(c);
        if (!loc.isBlank()) tokens.add(loc);
        if (!c.phone().isBlank()) tokens.add(c.phone());
        if (!c.email().isBlank()) tokens.add(c.email());
        if (!c.linkedinUrl().isBlank()) tokens.add(c.linkedinUrl());
        if (!c.githubOrPortfolio().isBlank()) tokens.add(c.githubOrPortfolio());
        if (!c.websiteUrl().isBlank()) tokens.add(c.websiteUrl());
        return tokens;
    }

    public static List<SkillCategory> resolveSkillRows(SkillsSection skills) {
        if (skills == null) return List.of();
        List<SkillCategory> rows = new ArrayList<>();
        if (skills.skillCategories() != null && !skills.skillCategories().isEmpty()) {
            for (SkillCategory sc : skills.skillCategories()) {
                if (!sc.category().isBlank() || !sc.items().isBlank()) {
                    rows.add(sc);
                }
            }
        } else {
            List<String> cloud = new ArrayList<>();
            List<String> infra = new ArrayList<>();
            List<String> devCicd = new ArrayList<>();
            List<String> sysNet = new ArrayList<>();
            List<String> otherCore = new ArrayList<>();

            for (String s : skills.coreSkills()) {
                String lower = s.toLowerCase(Locale.ROOT);
                if (CLOUD_TERMS.stream().anyMatch(lower::contains)) cloud.add(s);
                else if (IAC_CONTAINERS.stream().anyMatch(lower::contains)) infra.add(s);
                else if (CICD_DEV.stream().anyMatch(lower::contains)) devCicd.add(s);
                else if (SYSTEMS_NET.stream().anyMatch(lower::contains)) sysNet.add(s);
                else otherCore.add(s);
            }

            if (!cloud.isEmpty()) rows.add(new SkillCategory("Cloud", String.join(", ", cloud)));
            if (!infra.isEmpty()) rows.add(new SkillCategory("Infrastructure & Containers", String.join(", ", infra)));
            if (!devCicd.isEmpty()) rows.add(new SkillCategory("Engineering & CI/CD", String.join(", ", devCicd)));
            if (!sysNet.isEmpty()) rows.add(new SkillCategory("Systems & Networking", String.join(", ", sysNet)));
            if (!otherCore.isEmpty()) {
                String label = rows.isEmpty() ? "Core Technical Skills" : "Additional Technologies";
                rows.add(new SkillCategory(label, String.join(", ", otherCore)));
            }
            if (!skills.professionalSkills().isEmpty()) {
                rows.add(new SkillCategory("Professional Skills", String.join(", ", skills.professionalSkills())));
            }
        }

        String langLine = formatLanguagesLine(skills);
        if (!langLine.isBlank()) {
            rows.add(new SkillCategory("Languages", langLine));
        }
        return rows;
    }

    public static String formatDates(String sm, String sy, String em, String ey, boolean current) {
        String start = joinSpace(shortMonth(sm), sy);
        String end = current ? "Present" : joinSpace(shortMonth(em), ey);
        if (start.isBlank() && end.isBlank()) return "";
        if (start.isBlank()) return end;
        if (end.isBlank()) return start;
        return start + " \u2013 " + end;
    }

    static String shortMonth(String m) {
        if (m == null || m.isBlank()) return "";
        String t = m.strip();
        return switch (t.toLowerCase(Locale.ROOT)) {
            case "january" -> "Jan";
            case "february" -> "Feb";
            case "march" -> "Mar";
            case "april" -> "Apr";
            case "june" -> "Jun";
            case "july" -> "Jul";
            case "august" -> "Aug";
            case "september" -> "Sep";
            case "october" -> "Oct";
            case "november" -> "Nov";
            case "december" -> "Dec";
            default -> t;
        };
    }

    public static String formatEducationTitle(EducationItem ed) {
        if (ed.degree().isBlank()) return "";
        if (ed.fieldOfStudy().isBlank()
            || ed.degree().toLowerCase(Locale.ROOT).contains(ed.fieldOfStudy().toLowerCase(Locale.ROOT))) {
            return ed.degree();
        }
        return ed.degree() + " in " + ed.fieldOfStudy();
    }

    public static String formatEducationYear(EducationItem ed) {
        if (!ed.endYear().isBlank()) {
            return (!ed.startYear().isBlank() && !ed.startMonth().isBlank()
                ? formatDates(ed.startMonth(), ed.startYear(), ed.endMonth(), ed.endYear(), ed.currentlyStudying())
                : ed.endYear());
        }
        return formatDates(ed.startMonth(), ed.startYear(), ed.endMonth(), ed.endYear(), ed.currentlyStudying());
    }

    public static String formatEducationSingleLine(EducationItem ed) {
        List<String> segments = new ArrayList<>();
        String degree = formatEducationTitle(ed);
        if (!degree.isBlank()) segments.add(degree);

        String inst = ed.institution();
        if (!inst.isBlank()) {
            String edLoc = joinUniqueComma(ed.city(), ed.country().isBlank() ? ed.state() : ed.country());
            segments.add(!edLoc.isBlank() && !inst.toLowerCase(Locale.ROOT).contains(edLoc.toLowerCase(Locale.ROOT))
                ? inst + ", " + edLoc
                : inst);
        }

        String year = formatEducationYear(ed);
        if (!year.isBlank()) segments.add(year);

        if (!ed.honors().isBlank()) segments.add(ed.honors());
        else if (!ed.gpa().isBlank()) segments.add("GPA: " + ed.gpa() + (!ed.gpaScale().isBlank() ? "/" + ed.gpaScale() : ""));

        return String.join(" | ", segments);
    }

    public static String formatEducationSubtitle(EducationItem ed) {
        List<String> parts = new ArrayList<>();
        String inst = ed.institution();
        if (!inst.isBlank()) {
            String edLoc = joinUniqueComma(ed.city(), ed.country().isBlank() ? ed.state() : ed.country());
            parts.add(!edLoc.isBlank() && !inst.toLowerCase(Locale.ROOT).contains(edLoc.toLowerCase(Locale.ROOT))
                ? inst + ", " + edLoc
                : inst);
        }
        String endOrRange = formatEducationYear(ed);
        if (!endOrRange.isBlank()) parts.add(endOrRange);
        if (!ed.honors().isBlank()) parts.add(ed.honors());
        else if (!ed.gpa().isBlank()) parts.add("GPA: " + ed.gpa() + (!ed.gpaScale().isBlank() ? "/" + ed.gpaScale() : ""));
        return String.join(" | ", parts);
    }

    public static String formatExperienceCompanyAndLocation(ExperienceItem exp) {
        List<String> parts = new ArrayList<>();
        if (!exp.company().isBlank()) parts.add(exp.company());
        if (!exp.location().isBlank()) parts.add(exp.location());
        String empType = !exp.customEmploymentType().isBlank() ? exp.customEmploymentType() : exp.employmentType();
        if (!empType.isBlank() && !"Other".equalsIgnoreCase(empType)) parts.add(empType);
        return String.join(" | ", parts);
    }

    public static String formatExperienceSubtitle(ExperienceItem exp) {
        List<String> parts = new ArrayList<>();
        if (!exp.company().isBlank()) parts.add(exp.company());
        String dates = formatDates(exp.startMonth(), exp.startYear(), exp.endMonth(), exp.endYear(), exp.currentlyWorking());
        if (!dates.isBlank()) parts.add(dates);
        if (!exp.location().isBlank()) parts.add(exp.location());
        String empType = !exp.customEmploymentType().isBlank() ? exp.customEmploymentType() : exp.employmentType();
        if (!empType.isBlank() && !"Other".equalsIgnoreCase(empType)) parts.add(empType);
        return String.join(" | ", parts);
    }

    public static String formatProjectSubtitle(ProjectItem p) {
        List<String> parts = new ArrayList<>();
        if (!p.projectType().isBlank()) parts.add(p.projectType());
        if (!p.role().isBlank()) parts.add(p.role());
        String dates = formatDates(p.startMonth(), p.startYear(), p.endMonth(), p.endYear(), p.currentlyWorking());
        if (!dates.isBlank()) parts.add(dates);
        return String.join(" | ", parts);
    }

    public static String formatSkillsLine(SkillsSection skills) {
        List<String> all = new ArrayList<>();
        if (skills.skillCategories() != null) {
            for (SkillCategory sc : skills.skillCategories()) {
                if (!sc.items().isBlank()) all.add(sc.category() + ": " + sc.items());
            }
        }
        if (all.isEmpty()) {
            all.addAll(skills.coreSkills());
            for (String p : skills.professionalSkills()) {
                if (all.stream().noneMatch(s -> s.equalsIgnoreCase(p))) {
                    all.add(p);
                }
            }
            return String.join(" \u2022 ", all);
        }
        return String.join(" | ", all);
    }

    public static String formatLanguagesLine(SkillsSection skills) {
        List<String> items = new ArrayList<>();
        for (LanguageItem l : skills.languages()) {
            if (l.language().isBlank()) continue;
            StringBuilder sb = new StringBuilder(l.language());
            List<String> details = new ArrayList<>();
            if (!l.proficiency().isBlank()) details.add(l.proficiency());
            if (!l.testName().isBlank() && !"None".equalsIgnoreCase(l.testName())) {
                details.add(l.testName() + (!l.score().isBlank() ? " " + l.score() : ""));
            }
            if (!details.isEmpty()) {
                sb.append(" (").append(String.join(", ", details)).append(")");
            }
            items.add(sb.toString());
        }
        return String.join(" | ", items);
    }

    public static String buildFooterPrefix(ResumeContent content) {
        String name = !content.contact().fullName().isBlank() ? content.contact().fullName() : "Resume";
        String roleLabel = !content.contact().targetRoleTitle().isBlank()
            ? content.contact().targetRoleTitle().split("\\|")[0].strip() + " Resume"
            : (!content.careerTarget().targetRole().isBlank() ? content.careerTarget().targetRole() + " Resume" : "Professional Resume");
        return name + " | " + roleLabel + " | ";
    }

    public static Color parseHexColor(String hex, Color fallback) {
        if (hex == null || hex.isBlank()) return fallback;
        try {
            return Color.decode(hex.startsWith("#") ? hex : "#" + hex);
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public static String buildDownloadFilename(ResumeContent content, TemplateDefinition template, String extension) {
        String rawName = !content.contact().fullName().isBlank() ? content.contact().fullName() : "Resume";
        String safeName = rawName.replaceAll("[^a-zA-Z0-9]+", "_").replaceAll("^_+|_+$", "");
        if (safeName.isBlank()) safeName = "Resume";
        String safeTemplate = template.name().replaceAll("[^a-zA-Z0-9]+", "_").replaceAll("^_+|_+$", "");
        return safeName + "_" + safeTemplate + "." + extension.toLowerCase(Locale.ROOT);
    }

    public static String normalizeHttpsUrl(String url) {
        if (url == null || url.isBlank()) return null;
        String t = url.strip();
        if (t.startsWith("http://") || t.startsWith("https://") || t.startsWith("mailto:")) {
            return t;
        }
        if (t.contains("@") && !t.contains("/")) {
            return "mailto:" + t;
        }
        return "https://" + t;
    }

    static String joinSpace(String a, String b) {
        String ca = a != null ? a.strip() : "";
        String cb = b != null ? b.strip() : "";
        if (ca.isBlank()) return cb;
        if (cb.isBlank()) return ca;
        return ca + " " + cb;
    }

    private static String joinUniqueComma(String a, String b) {
        String ca = a != null ? a.strip() : "";
        String cb = b != null ? b.strip() : "";
        if (ca.isBlank()) return cb;
        if (cb.isBlank() || ca.equalsIgnoreCase(cb)) return ca;
        return ca + ", " + cb;
    }
}
