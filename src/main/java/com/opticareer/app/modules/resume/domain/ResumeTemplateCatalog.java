package com.opticareer.app.modules.resume.domain;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Authoritative catalog of curated ATS-compatible resume templates shared cleanly across
 * template discovery, frontend Live Preview styling tokens, SVG card thumbnails, and binary PDF/DOCX exporters.
 */
public final class ResumeTemplateCatalog {

    private ResumeTemplateCatalog() {}

    public enum HeaderAlignment {
        LEFT, CENTER
    }

    public enum DividerStyle {
        THIN_LINE, ACCENT_LINE, DOUBLE_RULE, ACCENT_BAR, SOFT_TINT
    }

    public enum Density {
        COMPACT, COMFORTABLE, SPACIOUS
    }

    public record TemplateDefinition(
        String code,
        String name,
        String badge,
        String tagline,
        String description,
        String category,
        boolean supportsAts,
        boolean premiumOnly,
        int sortOrder,
        TemplateStyle style
    ) {}

    public record TemplateStyle(
        String layoutStyle,
        String fontFamily,
        String headingFontFamily,
        String accentColor,
        String secondaryColor,
        String textColor,
        String mutedColor,
        HeaderAlignment headerAlignment,
        DividerStyle dividerStyle,
        String bulletSymbol,
        Density density,
        List<String> defaultSectionOrder,
        float nameFontSizePt,
        float sectionHeadingSizePt,
        float bodyFontSizePt
    ) {}

    public static final String DEFAULT_TEMPLATE_CODE = "ATS_MODERN_PROFESSIONAL";

    private static final List<String> ATS_MODERN_PRO_SECTION_ORDER = List.of(
        "SUMMARY", "SKILLS", "EXPERIENCE", "PROJECTS", "CERTIFICATIONS", "EDUCATION", "TRAINING"
    );

    private static final List<String> STANDARD_SECTION_ORDER = List.of(
        "SUMMARY", "EXPERIENCE", "SKILLS", "PROJECTS", "EDUCATION", "CERTIFICATIONS", "TRAINING"
    );

    private static final List<String> TECH_SECTION_ORDER = List.of(
        "SUMMARY", "SKILLS", "EXPERIENCE", "PROJECTS", "EDUCATION", "CERTIFICATIONS", "TRAINING"
    );

    public static final List<TemplateDefinition> TEMPLATES = List.of(
        new TemplateDefinition(
            "ATS_MODERN_PROFESSIONAL",
            "ATS Modern Professional",
            "Best for ATS",
            "Centered uppercase header, navy section dividers, 2-column technical skills grid, and right-aligned experience dates.",
            "Flagship ATS-verified layout featuring centered uppercase name & role title, crisp navy rules, categorized technical skills, bold-company/right-date experience rows, and clean page footers.",
            "ATS",
            true,
            false,
            1,
            new TemplateStyle(
                "ATS_MODERN_PRO",
                "Helvetica",
                "Helvetica",
                "#1E4E79",
                "#111827",
                "#1F2937",
                "#4B5563",
                HeaderAlignment.CENTER,
                DividerStyle.ACCENT_LINE,
                "•",
                Density.COMFORTABLE,
                ATS_MODERN_PRO_SECTION_ORDER,
                19.5f,
                10.5f,
                9.4f
            )
        ),
        new TemplateDefinition(
            "MINIMAL_ATS",
            "Minimal ATS",
            "Pure ATS",
            "Pure single-column monochrome layout engineered for maximum ATS parsing accuracy.",
            "Zero visual distractions with high-contrast section headers, standard Helvetica typography, and strict chronological reading order.",
            "ATS",
            true,
            false,
            2,
            new TemplateStyle(
                "SINGLE_COLUMN_CLASSIC",
                "Helvetica",
                "Helvetica",
                "#111827",
                "#374151",
                "#111827",
                "#4B5563",
                HeaderAlignment.LEFT,
                DividerStyle.THIN_LINE,
                "•",
                Density.COMFORTABLE,
                STANDARD_SECTION_ORDER,
                19f,
                10.5f,
                9.8f
            )
        ),
        new TemplateDefinition(
            "MODERN_PROFESSIONAL",
            "Modern Professional",
            "Most Popular",
            "Clean, professional, and ATS-friendly with subtle sky-blue section accents.",
            "Balanced white space, crisp sans-serif hierarchy, left accent rule on headers, and scannable bullet spacing ideal for mid-career and tech roles.",
            "MODERN",
            true,
            false,
            3,
            new TemplateStyle(
                "MODERN_ACCENT",
                "Helvetica",
                "Helvetica",
                "#0284C7",
                "#0F172A",
                "#1E293B",
                "#475569",
                HeaderAlignment.LEFT,
                DividerStyle.ACCENT_LINE,
                "•",
                Density.COMFORTABLE,
                STANDARD_SECTION_ORDER,
                20f,
                10.5f,
                9.8f
            )
        ),
        new TemplateDefinition(
            "EXECUTIVE_LUXURY",
            "Executive Luxury",
            "Executive",
            "Refined serif leadership typography paired with navy-and-slate structural rules.",
            "Built for senior engineers, engineering managers, and directors who want authoritative classic serif headings while maintaining full ATS compatibility.",
            "EXECUTIVE",
            true,
            false,
            4,
            new TemplateStyle(
                "EXECUTIVE_SERIF",
                "Helvetica",
                "Times-Roman",
                "#1E293B",
                "#B45309",
                "#0F172A",
                "#475569",
                HeaderAlignment.CENTER,
                DividerStyle.DOUBLE_RULE,
                "•",
                Density.SPACIOUS,
                STANDARD_SECTION_ORDER,
                21f,
                11f,
                10f
            )
        ),
        new TemplateDefinition(
            "SILICON_VALLEY",
            "Silicon Valley",
            "Best for Tech",
            "High-density software and cloud engineering format placing skills and impact front and center.",
            "Compact margins fit rich technical project bullets, cloud stack skills, and GitHub links cleanly onto one high-signal page.",
            "TECH",
            true,
            false,
            5,
            new TemplateStyle(
                "TECH_COMPACT",
                "Helvetica",
                "Helvetica",
                "#2563EB",
                "#1E40AF",
                "#111827",
                "#4B5563",
                HeaderAlignment.LEFT,
                DividerStyle.ACCENT_BAR,
                "•",
                Density.COMPACT,
                TECH_SECTION_ORDER,
                18.5f,
                10f,
                9.4f
            )
        ),
        new TemplateDefinition(
            "CREATIVE_PROFESSIONAL",
            "Creative Professional",
            "Recommended",
            "Fresh two-tone header band with modern teal typography that remains 100% ATS-linear.",
            "Delivers strong visual personality for product, design-engineering, and startup candidates without multi-column ATS parsing traps.",
            "CREATIVE",
            true,
            false,
            6,
            new TemplateStyle(
                "TWO_TONE_BANNER",
                "Helvetica",
                "Helvetica",
                "#0D9488",
                "#134E4A",
                "#1F2937",
                "#4B5563",
                HeaderAlignment.LEFT,
                DividerStyle.SOFT_TINT,
                "•",
                Density.COMFORTABLE,
                STANDARD_SECTION_ORDER,
                20f,
                10.5f,
                9.8f
            )
        )
    );

    public static Optional<TemplateDefinition> find(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = normalizeCode(code);
        return TEMPLATES.stream()
            .filter(t -> t.code().equals(normalized) || t.name().equalsIgnoreCase(code.trim()))
            .findFirst();
    }

    public static TemplateDefinition resolveOrDefault(String code) {
        return find(code).orElse(TEMPLATES.get(0));
    }

    public static String normalizeCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return DEFAULT_TEMPLATE_CODE;
        }
        String normalized = raw.trim()
            .replace('-', '_')
            .replace(' ', '_')
            .toUpperCase(Locale.ROOT);
        return switch (normalized) {
            case "ATS_MODERN_PROFESSIONAL", "ATS_MODERN_PRO", "ATS_MODERN" -> "ATS_MODERN_PROFESSIONAL";
            case "MINIMAL_ATS", "MINIMAL" -> "MINIMAL_ATS";
            case "MODERN_PROFESSIONAL", "MODERN" -> "MODERN_PROFESSIONAL";
            case "EXECUTIVE_LUXURY", "EXECUTIVE" -> "EXECUTIVE_LUXURY";
            case "SILICON_VALLEY", "TECH" -> "SILICON_VALLEY";
            case "CREATIVE_PROFESSIONAL", "CREATIVE" -> "CREATIVE_PROFESSIONAL";
            default -> normalized;
        };
    }

    /**
     * Generates a crisp vector miniature preview SVG reflecting the template's real header geometry,
     * palette, categorized skills / right-aligned date structure, and typography hierarchy.
     */
    public static String renderPreviewSvg(TemplateDefinition template) {
        TemplateStyle s = template.style();
        String accent = s.accentColor();
        String secondary = s.secondaryColor();
        boolean centered = s.headerAlignment() == HeaderAlignment.CENTER;
        boolean hasBanner = "TWO_TONE_BANNER".equals(s.layoutStyle());
        boolean hasLeftStripe = "MODERN_ACCENT".equals(s.layoutStyle());
        boolean isAtsModernPro = "ATS_MODERN_PRO".equals(s.layoutStyle());
        boolean isCompact = s.density() == Density.COMPACT;

        StringBuilder svg = new StringBuilder(1600);
        svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 180 236\" width=\"180\" height=\"236\" role=\"img\" aria-label=\"")
            .append(escapeXml(template.name()))
            .append(" preview\">\n");
        svg.append("  <rect x=\"0\" y=\"0\" width=\"180\" height=\"236\" rx=\"8\" fill=\"#FFFFFF\" stroke=\"#E2E8F0\" stroke-width=\"1\"/>\n");

        if (hasBanner) {
            svg.append("  <rect x=\"0\" y=\"0\" width=\"180\" height=\"46\" rx=\"8\" fill=\"").append(accent).append("\" fill-opacity=\"0.12\"/>\n");
            svg.append("  <rect x=\"0\" y=\"42\" width=\"180\" height=\"4\" fill=\"").append(accent).append("\"/>\n");
        } else if (hasLeftStripe) {
            svg.append("  <rect x=\"10\" y=\"14\" width=\"4\" height=\"28\" rx=\"2\" fill=\"").append(accent).append("\"/>\n");
        } else if ("EXECUTIVE_SERIF".equals(s.layoutStyle())) {
            svg.append("  <rect x=\"14\" y=\"10\" width=\"152\" height=\"2\" fill=\"").append(secondary).append("\"/>\n");
        }

        int nameX = centered ? 40 : (hasLeftStripe ? 20 : 14);
        int nameW = centered ? 100 : 88;
        int subX = centered ? 35 : nameX;
        int subW = centered ? 110 : 62;
        svg.append("  <rect x=\"").append(nameX).append("\" y=\"15\" width=\"").append(nameW).append("\" height=\"8\" rx=\"2\" fill=\"").append(secondary).append("\"/>\n");
        svg.append("  <rect x=\"").append(subX).append("\" y=\"26\" width=\"").append(subW).append("\" height=\"4\" rx=\"2\" fill=\"").append(accent).append("\"/>\n");
        svg.append("  <rect x=\"").append(centered ? 28 : nameX).append("\" y=\"33\" width=\"").append(centered ? 124 : 124).append("\" height=\"3\" rx=\"1.5\" fill=\"#94A3B8\"/>\n");

        if (isAtsModernPro) {
            svg.append("  <line x1=\"14\" y1=\"41\" x2=\"166\" y2=\"41\" stroke=\"").append(accent).append("\" stroke-width=\"1.4\"/>\n");
        } else if ("EXECUTIVE_SERIF".equals(s.layoutStyle())) {
            svg.append("  <line x1=\"14\" y1=\"45\" x2=\"166\" y2=\"45\" stroke=\"").append(accent).append("\" stroke-width=\"1.2\"/>\n");
            svg.append("  <line x1=\"14\" y1=\"47.5\" x2=\"166\" y2=\"47.5\" stroke=\"").append(secondary).append("\" stroke-width=\"0.6\"/>\n");
        }

        int y = isAtsModernPro ? 49 : 56;
        int stepGap = isCompact ? 34 : 38;
        List<String> previewSections = s.defaultSectionOrder().subList(0, Math.min(4, s.defaultSectionOrder().size()));
        for (String sec : previewSections) {
            if ("ACCENT_BAR".equals(s.dividerStyle().name())) {
                svg.append("  <rect x=\"14\" y=\"").append(y).append("\" width=\"152\" height=\"9\" rx=\"2\" fill=\"").append(accent).append("\" fill-opacity=\"0.10\"/>\n");
                svg.append("  <rect x=\"17\" y=\"").append(y + 2.5).append("\" width=\"42\" height=\"4\" rx=\"1.5\" fill=\"").append(accent).append("\"/>\n");
            } else {
                svg.append("  <rect x=\"14\" y=\"").append(y).append("\" width=\"54\" height=\"4\" rx=\"1.5\" fill=\"").append(accent).append("\"/>\n");
                svg.append("  <line x1=\"14\" y1=\"").append(y + 7).append("\" x2=\"166\" y2=\"").append(y + 7).append("\" stroke=\"").append(accent).append("\" stroke-opacity=\"").append(isAtsModernPro ? "0.85" : "0.35").append("\" stroke-width=\"0.9\"/>\n");
            }

            if ("SKILLS".equals(sec) && isAtsModernPro) {
                for (int r = 0; r < 3; r++) {
                    int ry = y + 11 + (r * 7);
                    svg.append("  <rect x=\"14\" y=\"").append(ry).append("\" width=\"34\" height=\"3.5\" rx=\"1\" fill=\"#334155\"/>\n");
                    svg.append("  <rect x=\"54\" y=\"").append(ry).append("\" width=\"108\" height=\"3\" rx=\"1.2\" fill=\"#94A3B8\"/>\n");
                }
            } else if ("SKILLS".equals(sec)) {
                int pillX = 14;
                for (int p = 0; p < 4; p++) {
                    int pw = 28 + (p % 2) * 8;
                    svg.append("  <rect x=\"").append(pillX).append("\" y=\"").append(y + 12).append("\" width=\"").append(pw).append("\" height=\"7\" rx=\"3.5\" fill=\"#F1F5F9\" stroke=\"#CBD5E1\" stroke-width=\"0.5\"/>\n");
                    pillX += pw + 4;
                }
                svg.append("  <rect x=\"14\" y=\"").append(y + 22).append("\" width=\"95\" height=\"3\" rx=\"1.5\" fill=\"#CBD5E1\"/>\n");
            } else if ("EXPERIENCE".equals(sec) && isAtsModernPro) {
                svg.append("  <rect x=\"14\" y=\"").append(y + 11).append("\" width=\"84\" height=\"3.8\" rx=\"1.2\" fill=\"#1E293B\"/>\n");
                svg.append("  <rect x=\"134\" y=\"").append(y + 11).append("\" width=\"32\" height=\"3.5\" rx=\"1.2\" fill=\"#334155\"/>\n");
                svg.append("  <circle cx=\"18\" cy=\"").append(y + 19).append("\" r=\"1.3\" fill=\"#334155\"/>\n");
                svg.append("  <rect x=\"23\" y=\"").append(y + 17.5).append("\" width=\"138\" height=\"2.8\" rx=\"1.2\" fill=\"#94A3B8\"/>\n");
                svg.append("  <circle cx=\"18\" cy=\"").append(y + 25).append("\" r=\"1.3\" fill=\"#334155\"/>\n");
                svg.append("  <rect x=\"23\" y=\"").append(y + 23.5).append("\" width=\"126\" height=\"2.8\" rx=\"1.2\" fill=\"#94A3B8\"/>\n");
            } else {
                svg.append("  <rect x=\"14\" y=\"").append(y + 11).append("\" width=\"96\" height=\"3.5\" rx=\"1.5\" fill=\"#64748B\"/>\n");
                svg.append("  <rect x=\"18\" y=\"").append(y + 17).append("\" width=\"142\" height=\"2.8\" rx=\"1.4\" fill=\"#CBD5E1\"/>\n");
                svg.append("  <rect x=\"18\" y=\"").append(y + 22).append("\" width=\"128\" height=\"2.8\" rx=\"1.4\" fill=\"#CBD5E1\"/>\n");
                if (y + stepGap + 15 < 224) {
                    svg.append("  <rect x=\"18\" y=\"").append(y + 27).append("\" width=\"112\" height=\"2.8\" rx=\"1.4\" fill=\"#CBD5E1\"/>\n");
                }
            }
            y += stepGap;
        }

        if (isAtsModernPro) {
            svg.append("  <rect x=\"54\" y=\"222\" width=\"72\" height=\"2.6\" rx=\"1.3\" fill=\"#94A3B8\"/>\n");
        }
        svg.append("</svg>");
        return svg.toString();
    }

    private static String escapeXml(String input) {
        return input.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;");
    }
}
