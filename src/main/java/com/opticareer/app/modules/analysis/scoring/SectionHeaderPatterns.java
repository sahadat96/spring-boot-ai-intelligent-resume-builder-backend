package com.opticareer.app.modules.analysis.scoring;

import com.opticareer.app.modules.analysis.domain.ResumeSection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

public final class SectionHeaderPatterns {
    private SectionHeaderPatterns() {}

    private static final Map<Pattern, ResumeSection> PATTERNS = new LinkedHashMap<>();

    private static final Pattern ZERO_WIDTH_PATTERN = Pattern.compile("[\\u200B-\\u200D\\uFEFF]");
    private static final Pattern LEADING_PREFIX_PATTERN = Pattern.compile(
        "^(?:[\\s\\u00A0]+"
            + "|[\\u2022\\u25AA\\u25AB\\u25B8\\u25BA\\u25CF\\u25CB\\u25E6\\u25A0\\u25A1\\u00B7\\u2219\\u22C5\\u2192\\u27A4\\u27A2\\u2013\\u2014\\u2212\\u00A7\\u25C6\\u25C7\\u2605\\u2606\\u2713\\u2714\\-*+>|]+"
            + "|\\d{1,2}(?:\\.\\d{1,2})+[.):]?\\s+"
            + "|(?:\\d{1,2}|[IVX]{1,4})(?:[.):]|\\s+-)\\s*)+"
    );
    private static final Pattern TRAILING_DECORATION_PATTERN = Pattern.compile(
        "[\\s\\u00A0:\\u2013\\u2014\\u2022\\u00B7\\-]+$"
    );

    static {
        add("(?:contact|personal)\\s*(?:info(?:rmation)?|details)?", ResumeSection.CONTACT);
        add("(?:professional\\s+)?summary|profile|about\\s*me", ResumeSection.SUMMARY);
        add("(?:career\\s+)?objective", ResumeSection.OBJECTIVE);
        add("(?:work|professional|employment|career)\\s*(?:experience|history)|experience", ResumeSection.EXPERIENCE);
        add("education(?:al)?(?:\\s+(?:background|history|qualifications|credentials|details|(?:and|&)\\s+training))?|academic(?:s|\\s+(?:background|history|qualifications|credentials|profile))?", ResumeSection.EDUCATION);
        add("(?:technical\\s+|core\\s+|key\\s+|relevant\\s+|professional\\s+|additional\\s+|hard\\s+|soft\\s+|it\\s+)?skills(?:\\s+(?:summary|overview|matrix|(?:and|&)\\s+(?:competencies|expertise|abilities|tools|technologies)))?|tools\\s+(?:and|&)\\s+technologies|(?:technical\\s+|core\\s+)?(?:competencies|expertise|proficiencies)|technologies", ResumeSection.SKILLS);
        add("certifications?|licenses?|accreditations?|credentials", ResumeSection.CERTIFICATIONS);
        add("(?:personal|academic|selected)?\\s*projects?", ResumeSection.PROJECTS);
        add("(?:awards?|honors?|achievements?|recognition)(?:\\s+(?:and|&)\\s+(?:honors?|achievements?))?", ResumeSection.AWARDS);
        add("publications?|papers?|research(?:\\s+publications?)?", ResumeSection.PUBLICATIONS);
        add("languages?|linguistic", ResumeSection.LANGUAGES);
        add("volunteer(?:ing)?(?:\\s+(?:experience|work))?|community\\s+(?:service|involvement)", ResumeSection.VOLUNTEER);
        add("references?", ResumeSection.REFERENCES);
    }

    private static void add(String regex, ResumeSection section) {
        PATTERNS.put(Pattern.compile("^\\s*" + regex + "\\s*:?\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.MULTILINE), section);
    }

    public static Map<Pattern, ResumeSection> patterns() {
        return PATTERNS;
    }

    public static String normalizeHeader(String rawLine) {
        if (rawLine == null) return "";
        String cleaned = ZERO_WIDTH_PATTERN.matcher(rawLine).replaceAll("");
        cleaned = LEADING_PREFIX_PATTERN.matcher(cleaned).replaceFirst("");
        cleaned = TRAILING_DECORATION_PATTERN.matcher(cleaned).replaceFirst("");
        cleaned = cleaned.replaceAll("[\\s\\u00A0]+", " ").trim();
        return cleaned;
    }

    public static ResumeSection match(String rawLine) {
        String normalized = normalizeHeader(rawLine);
        if (normalized.isEmpty() || normalized.length() > 60) {
            return null;
        }
        for (var entry : PATTERNS.entrySet()) {
            if (entry.getKey().matcher(normalized).matches()) {
                return entry.getValue();
            }
        }
        return null;
    }
}
