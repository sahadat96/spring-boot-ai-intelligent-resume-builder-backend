package com.opticareer.app.modules.resume.rendering;

import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.modules.resume.domain.ResumeContent.*;
import com.opticareer.app.modules.resume.domain.ResumeContentDocumentMapper;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.TemplateDefinition;
import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Shared formatting and layout helpers shared between PDF and DOCX resume renderers
 * to ensure 1-to-1 structural fidelity across all 6 templates.
 */
public final class ExportFormattingHelper {

    private ExportFormattingHelper() {}

    static List<String> contactLineTokens(Contact c) {
        List<String> tokens = new ArrayList<>();
        if (!c.email().isBlank()) tokens.add(c.email());
        if (!c.phone().isBlank()) tokens.add(c.phone());
        String loc = ResumeContentDocumentMapper.formatLocation(c);
        if (!loc.isBlank()) tokens.add(loc);
        if (!c.linkedinUrl().isBlank()) tokens.add(c.linkedinUrl());
        if (!c.githubOrPortfolio().isBlank()) tokens.add(c.githubOrPortfolio());
        if (!c.websiteUrl().isBlank()) tokens.add(c.websiteUrl());
        return tokens;
    }

    static String formatDates(String sm, String sy, String em, String ey, boolean current) {
        String start = joinSpace(sm, sy);
        String end = current ? "Present" : joinSpace(em, ey);
        if (start.isBlank() && end.isBlank()) return "";
        if (start.isBlank()) return end;
        if (end.isBlank()) return start;
        return start + " - " + end;
    }

    static String formatEducationSubtitle(EducationItem ed) {
        List<String> parts = new ArrayList<>();
        if (!ed.institution().isBlank()) parts.add(ed.institution());
        String dates = formatDates(ed.startMonth(), ed.startYear(), ed.endMonth(), ed.endYear(), ed.currentlyStudying());
        if (!dates.isBlank()) parts.add(dates);
        if (!ed.gpa().isBlank()) {
            parts.add("GPA: " + ed.gpa() + (!ed.gpaScale().isBlank() ? "/" + ed.gpaScale() : ""));
        }
        return String.join(" | ", parts);
    }

    static String formatExperienceSubtitle(ExperienceItem exp) {
        List<String> parts = new ArrayList<>();
        if (!exp.company().isBlank()) parts.add(exp.company());
        String dates = formatDates(exp.startMonth(), exp.startYear(), exp.endMonth(), exp.endYear(), exp.currentlyWorking());
        if (!dates.isBlank()) parts.add(dates);
        if (!exp.location().isBlank()) parts.add(exp.location());
        String empType = !exp.customEmploymentType().isBlank() ? exp.customEmploymentType() : exp.employmentType();
        if (!empType.isBlank() && !"Other".equalsIgnoreCase(empType)) parts.add(empType);
        return String.join(" | ", parts);
    }

    static String formatProjectSubtitle(ProjectItem p) {
        List<String> parts = new ArrayList<>();
        if (!p.projectType().isBlank()) parts.add(p.projectType());
        if (!p.role().isBlank()) parts.add(p.role());
        String dates = formatDates(p.startMonth(), p.startYear(), p.endMonth(), p.endYear(), p.currentlyWorking());
        if (!dates.isBlank()) parts.add(dates);
        return String.join(" | ", parts);
    }

    static String formatSkillsLine(SkillsSection skills) {
        List<String> all = new ArrayList<>();
        all.addAll(skills.coreSkills());
        for (String p : skills.professionalSkills()) {
            if (all.stream().noneMatch(s -> s.equalsIgnoreCase(p))) {
                all.add(p);
            }
        }
        return String.join(" • ", all);
    }

    static String formatLanguagesLine(SkillsSection skills) {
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

    static Color parseHexColor(String hex, Color fallback) {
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

    static String normalizeHttpsUrl(String url) {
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
}
