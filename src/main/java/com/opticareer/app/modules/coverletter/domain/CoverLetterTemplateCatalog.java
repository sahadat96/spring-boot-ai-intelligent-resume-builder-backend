package com.opticareer.app.modules.coverletter.domain;

import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.Density;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.DividerStyle;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.HeaderAlignment;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Authoritative catalog of 5 curated ATS-compatible Cover Letter templates shared across
 * template discovery, frontend Live Preview styling tokens, SVG thumbnails, and PDF/DOCX exporters.
 */
public final class CoverLetterTemplateCatalog {

    private CoverLetterTemplateCatalog() {}

    public record CoverLetterTemplateStyle(
        String layoutStyle,
        String fontFamily,
        String headingFontFamily,
        String accentColor,
        String secondaryColor,
        String textColor,
        String mutedColor,
        HeaderAlignment headerAlignment,
        DividerStyle dividerStyle,
        Density density,
        float nameFontSizePt,
        float bodyFontSizePt
    ) {}

    public record CoverLetterTemplateDefinition(
        String code,
        String name,
        String badge,
        String tagline,
        String description,
        String category,
        boolean supportsAts,
        boolean premiumOnly,
        int sortOrder,
        CoverLetterTemplateStyle style
    ) {}

    public static final String DEFAULT_TEMPLATE_CODE = "MODERN_PROFESSIONAL";

    public static final List<CoverLetterTemplateDefinition> TEMPLATES = List.of(
        new CoverLetterTemplateDefinition(
            "MODERN_PROFESSIONAL",
            "Modern Professional",
            "Most Popular",
            "Clean left-aligned header with crisp sky-blue accent divider matching our Live Preview.",
            "Balanced typography, clean contact metadata bar, and structured business-letter spacing engineered for maximum readability and ATS parsing.",
            "MODERN",
            true,
            false,
            1,
            new CoverLetterTemplateStyle(
                "MODERN_ACCENT",
                "Helvetica",
                "Helvetica",
                "#0284C7",
                "#0F172A",
                "#1E293B",
                "#475569",
                HeaderAlignment.LEFT,
                DividerStyle.ACCENT_LINE,
                Density.COMFORTABLE,
                19f,
                10f
            )
        ),
        new CoverLetterTemplateDefinition(
            "ATS_CLASSIC",
            "ATS Classic",
            "Best for ATS",
            "Centered uppercase candidate header with authoritative navy accent rule.",
            "Pairs 1-to-1 with ATS Modern Professional resumes, featuring centered contact details and crisp executive business-letter margins.",
            "ATS",
            true,
            false,
            2,
            new CoverLetterTemplateStyle(
                "ATS_MODERN_PRO",
                "Helvetica",
                "Helvetica",
                "#1E4E79",
                "#111827",
                "#1F2937",
                "#4B5563",
                HeaderAlignment.CENTER,
                DividerStyle.ACCENT_LINE,
                Density.COMFORTABLE,
                19f,
                10f
            )
        ),
        new CoverLetterTemplateDefinition(
            "MINIMAL_CLEAN",
            "Minimal Clean",
            "Pure ATS",
            "Pure monochrome single-column letter built for strict ATS and corporate portals.",
            "Zero decorative clutter with high-contrast black-and-slate hierarchy and crisp hairline divider.",
            "ATS",
            true,
            false,
            3,
            new CoverLetterTemplateStyle(
                "SINGLE_COLUMN_CLASSIC",
                "Helvetica",
                "Helvetica",
                "#111827",
                "#374151",
                "#111827",
                "#4B5563",
                HeaderAlignment.LEFT,
                DividerStyle.THIN_LINE,
                Density.COMFORTABLE,
                18.5f,
                10f
            )
        ),
        new CoverLetterTemplateDefinition(
            "EXECUTIVE_LUXURY",
            "Executive Luxury",
            "Executive",
            "Refined serif leadership header paired with navy-and-gold double structural rules.",
            "Designed for senior engineers, directors, and leadership roles seeking authoritative editorial polish.",
            "EXECUTIVE",
            true,
            false,
            4,
            new CoverLetterTemplateStyle(
                "EXECUTIVE_SERIF",
                "Helvetica",
                "Times-Roman",
                "#1E293B",
                "#B45309",
                "#0F172A",
                "#475569",
                HeaderAlignment.CENTER,
                DividerStyle.DOUBLE_RULE,
                Density.SPACIOUS,
                20.5f,
                10.2f
            )
        ),
        new CoverLetterTemplateDefinition(
            "CREATIVE_PROFESSIONAL",
            "Creative Professional",
            "Recommended",
            "Fresh two-tone teal header band with modern sans-serif typography.",
            "Delivers strong visual personality for product, design-engineering, and startup candidates while remaining 100% ATS-linear.",
            "CREATIVE",
            true,
            false,
            5,
            new CoverLetterTemplateStyle(
                "TWO_TONE_BANNER",
                "Helvetica",
                "Helvetica",
                "#0D9488",
                "#134E4A",
                "#1F2937",
                "#4B5563",
                HeaderAlignment.LEFT,
                DividerStyle.SOFT_TINT,
                Density.COMFORTABLE,
                19.5f,
                10f
            )
        )
    );

    public static Optional<CoverLetterTemplateDefinition> find(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        String normalized = normalizeCode(code);
        return TEMPLATES.stream()
            .filter(t -> t.code().equals(normalized) || t.name().equalsIgnoreCase(code.trim()))
            .findFirst();
    }

    public static CoverLetterTemplateDefinition resolveOrDefault(String code) {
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
            case "MODERN_PROFESSIONAL", "MODERN" -> "MODERN_PROFESSIONAL";
            case "ATS_CLASSIC", "ATS_MODERN_PROFESSIONAL", "ATS_MODERN_PRO" -> "ATS_CLASSIC";
            case "MINIMAL_CLEAN", "MINIMAL_ATS", "MINIMAL" -> "MINIMAL_CLEAN";
            case "EXECUTIVE_LUXURY", "EXECUTIVE" -> "EXECUTIVE_LUXURY";
            case "CREATIVE_PROFESSIONAL", "CREATIVE" -> "CREATIVE_PROFESSIONAL";
            default -> normalized;
        };
    }

    public static String renderPreviewSvg(CoverLetterTemplateDefinition template) {
        CoverLetterTemplateStyle s = template.style();
        String accent = s.accentColor();
        String secondary = s.secondaryColor();
        boolean centered = s.headerAlignment() == HeaderAlignment.CENTER;
        boolean hasBanner = "TWO_TONE_BANNER".equals(s.layoutStyle());
        boolean isExec = "EXECUTIVE_SERIF".equals(s.layoutStyle());

        StringBuilder svg = new StringBuilder(1400);
        svg.append("<svg xmlns=\"http://www.w3.org/2000/svg\" viewBox=\"0 0 180 236\" width=\"180\" height=\"236\" role=\"img\" aria-label=\"")
            .append(escapeXml(template.name()))
            .append(" preview\">\n");
        svg.append("  <rect x=\"0\" y=\"0\" width=\"180\" height=\"236\" rx=\"8\" fill=\"#FFFFFF\" stroke=\"#E2E8F0\" stroke-width=\"1\"/>\n");

        if (hasBanner) {
            svg.append("  <rect x=\"0\" y=\"0\" width=\"180\" height=\"42\" rx=\"8\" fill=\"").append(accent).append("\" fill-opacity=\"0.12\"/>\n");
            svg.append("  <rect x=\"0\" y=\"39\" width=\"180\" height=\"3\" fill=\"").append(accent).append("\"/>\n");
        } else if (isExec) {
            svg.append("  <rect x=\"16\" y=\"10\" width=\"148\" height=\"2\" fill=\"").append(secondary).append("\"/>\n");
        }

        int nameX = centered ? 44 : 16;
        int nameW = centered ? 92 : 76;
        int contactX = centered ? 28 : 16;
        int contactW = 124;

        svg.append("  <rect x=\"").append(nameX).append("\" y=\"16\" width=\"").append(nameW).append("\" height=\"7\" rx=\"2\" fill=\"").append(secondary).append("\"/>\n");
        svg.append("  <rect x=\"").append(contactX).append("\" y=\"27\" width=\"").append(contactW).append("\" height=\"3\" rx=\"1.5\" fill=\"#94A3B8\"/>\n");

        if (!hasBanner) {
            if (isExec) {
                svg.append("  <line x1=\"16\" y1=\"36\" x2=\"164\" y2=\"36\" stroke=\"").append(accent).append("\" stroke-width=\"1.2\"/>\n");
                svg.append("  <line x1=\"16\" y1=\"38.5\" x2=\"164\" y2=\"38.5\" stroke=\"").append(secondary).append("\" stroke-width=\"0.6\"/>\n");
            } else {
                svg.append("  <line x1=\"16\" y1=\"36\" x2=\"164\" y2=\"36\" stroke=\"").append(accent).append("\" stroke-width=\"1.1\"/>\n");
            }
        }

        // Date & recipient block
        svg.append("  <rect x=\"16\" y=\"48\" width=\"42\" height=\"3\" rx=\"1.5\" fill=\"#64748B\"/>\n");
        svg.append("  <rect x=\"16\" y=\"58\" width=\"56\" height=\"3\" rx=\"1.5\" fill=\"#334155\"/>\n");
        svg.append("  <rect x=\"16\" y=\"63\" width=\"68\" height=\"3\" rx=\"1.5\" fill=\"#64748B\"/>\n");
        svg.append("  <rect x=\"16\" y=\"68\" width=\"52\" height=\"3\" rx=\"1.5\" fill=\"#64748B\"/>\n");

        // Salutation
        svg.append("  <rect x=\"16\" y=\"81\" width=\"64\" height=\"3.5\" rx=\"1.5\" fill=\"").append(secondary).append("\"/>\n");

        // Paragraph 1
        int y = 93;
        for (int p = 0; p < 3; p++) {
            svg.append("  <rect x=\"16\" y=\"").append(y).append("\" width=\"148\" height=\"2.8\" rx=\"1.4\" fill=\"#CBD5E1\"/>\n");
            svg.append("  <rect x=\"16\" y=\"").append(y + 5.5).append("\" width=\"142\" height=\"2.8\" rx=\"1.4\" fill=\"#CBD5E1\"/>\n");
            svg.append("  <rect x=\"16\" y=\"").append(y + 11).append("\" width=\"146\" height=\"2.8\" rx=\"1.4\" fill=\"#CBD5E1\"/>\n");
            svg.append("  <rect x=\"16\" y=\"").append(y + 16.5).append("\" width=\"108\" height=\"2.8\" rx=\"1.4\" fill=\"#CBD5E1\"/>\n");
            y += 28;
        }

        // Closing + Signature
        svg.append("  <rect x=\"16\" y=\"186\" width=\"34\" height=\"3\" rx=\"1.5\" fill=\"#64748B\"/>\n");
        svg.append("  <rect x=\"16\" y=\"196\" width=\"62\" height=\"4\" rx=\"1.5\" fill=\"").append(secondary).append("\"/>\n");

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
