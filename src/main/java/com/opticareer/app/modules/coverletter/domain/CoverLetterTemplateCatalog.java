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
 *
 * <p>All 5 templates adhere to the standardized baseline export specification:
 * US Letter (8.5 × 11 in), 1-inch (72 pt) margins, Calibri font family, 22 pt bold name,
 * 10 pt contact details, 11 pt body text, 1.15 line spacing, 8 pt paragraph spacing,
 * left-aligned body text, and 1-page maximum (with subtle auto-tightening when slightly over 350 words).
 */
public final class CoverLetterTemplateCatalog {

    private CoverLetterTemplateCatalog() {}

    public static final String STANDARD_PAGE_SIZE = "LETTER";
    public static final float STANDARD_MARGIN_PT = 72f;
    public static final String STANDARD_FONT_FAMILY = "Calibri";
    public static final float STANDARD_NAME_FONT_SIZE_PT = 22f;
    public static final float STANDARD_CONTACT_FONT_SIZE_PT = 10f;
    public static final float STANDARD_BODY_FONT_SIZE_PT = 11f;
    public static final float STANDARD_LINE_SPACING = 1.15f;
    public static final float STANDARD_PARAGRAPH_SPACING_PT = 8f;
    public static final int TARGET_MIN_WORDS = 250;
    public static final int TARGET_MAX_WORDS = 350;
    public static final int MAX_PAGES = 1;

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
            "Balanced Calibri typography, 1-inch US Letter margins, and structured business-letter spacing engineered for maximum readability and ATS parsing.",
            "MODERN",
            true,
            false,
            1,
            new CoverLetterTemplateStyle(
                "MODERN_ACCENT",
                STANDARD_FONT_FAMILY,
                STANDARD_FONT_FAMILY,
                "#0284C7",
                "#0F172A",
                "#1E293B",
                "#475569",
                HeaderAlignment.LEFT,
                DividerStyle.ACCENT_LINE,
                Density.COMFORTABLE,
                STANDARD_NAME_FONT_SIZE_PT,
                STANDARD_BODY_FONT_SIZE_PT
            )
        ),
        new CoverLetterTemplateDefinition(
            "ATS_CLASSIC",
            "ATS Classic",
            "Best for ATS",
            "Centered uppercase candidate header with authoritative navy accent rule.",
            "Pairs 1-to-1 with ATS Modern Professional resumes, featuring centered header details, Calibri typography, and 1-inch US Letter margins.",
            "ATS",
            true,
            false,
            2,
            new CoverLetterTemplateStyle(
                "ATS_MODERN_PRO",
                STANDARD_FONT_FAMILY,
                STANDARD_FONT_FAMILY,
                "#1E4E79",
                "#111827",
                "#1F2937",
                "#4B5563",
                HeaderAlignment.CENTER,
                DividerStyle.ACCENT_LINE,
                Density.COMFORTABLE,
                STANDARD_NAME_FONT_SIZE_PT,
                STANDARD_BODY_FONT_SIZE_PT
            )
        ),
        new CoverLetterTemplateDefinition(
            "MINIMAL_CLEAN",
            "Minimal Clean",
            "Pure ATS",
            "Pure monochrome single-column letter built for strict ATS and corporate portals.",
            "Zero decorative clutter with high-contrast black-and-slate hierarchy, Calibri typography, and crisp hairline divider.",
            "ATS",
            true,
            false,
            3,
            new CoverLetterTemplateStyle(
                "SINGLE_COLUMN_CLASSIC",
                STANDARD_FONT_FAMILY,
                STANDARD_FONT_FAMILY,
                "#111827",
                "#374151",
                "#111827",
                "#4B5563",
                HeaderAlignment.LEFT,
                DividerStyle.THIN_LINE,
                Density.COMFORTABLE,
                STANDARD_NAME_FONT_SIZE_PT,
                STANDARD_BODY_FONT_SIZE_PT
            )
        ),
        new CoverLetterTemplateDefinition(
            "EXECUTIVE_LUXURY",
            "Executive Luxury",
            "Executive",
            "Refined leadership header paired with navy-and-gold double structural rules.",
            "Designed for senior engineers, directors, and leadership roles with authoritative editorial polish and standardized 1-inch US Letter Calibri formatting.",
            "EXECUTIVE",
            true,
            false,
            4,
            new CoverLetterTemplateStyle(
                "EXECUTIVE_SERIF",
                STANDARD_FONT_FAMILY,
                STANDARD_FONT_FAMILY,
                "#1E293B",
                "#B45309",
                "#0F172A",
                "#475569",
                HeaderAlignment.CENTER,
                DividerStyle.DOUBLE_RULE,
                Density.COMFORTABLE,
                STANDARD_NAME_FONT_SIZE_PT,
                STANDARD_BODY_FONT_SIZE_PT
            )
        ),
        new CoverLetterTemplateDefinition(
            "CREATIVE_PROFESSIONAL",
            "Creative Professional",
            "Recommended",
            "Fresh two-tone teal header band with modern Calibri typography.",
            "Delivers strong visual personality for product, design-engineering, and startup candidates while staying 100% ATS-linear on a single US Letter page.",
            "CREATIVE",
            true,
            false,
            5,
            new CoverLetterTemplateStyle(
                "TWO_TONE_BANNER",
                STANDARD_FONT_FAMILY,
                STANDARD_FONT_FAMILY,
                "#0D9488",
                "#134E4A",
                "#1F2937",
                "#4B5563",
                HeaderAlignment.LEFT,
                DividerStyle.SOFT_TINT,
                Density.COMFORTABLE,
                STANDARD_NAME_FONT_SIZE_PT,
                STANDARD_BODY_FONT_SIZE_PT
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
            svg.append("  <rect x=\"21\" y=\"12\" width=\"138\" height=\"2\" fill=\"").append(secondary).append("\"/>\n");
        }

        int nameX = centered ? 44 : 21;
        int nameW = centered ? 92 : 76;
        int contactX = centered ? 28 : 21;
        int contactW = 124;

        svg.append("  <rect x=\"").append(nameX).append("\" y=\"18\" width=\"").append(nameW).append("\" height=\"7\" rx=\"2\" fill=\"").append(secondary).append("\"/>\n");
        svg.append("  <rect x=\"").append(contactX).append("\" y=\"29\" width=\"").append(contactW).append("\" height=\"3\" rx=\"1.5\" fill=\"#94A3B8\"/>\n");

        if (!hasBanner) {
            if (isExec) {
                svg.append("  <line x1=\"21\" y1=\"38\" x2=\"159\" y2=\"38\" stroke=\"").append(accent).append("\" stroke-width=\"1.2\"/>\n");
                svg.append("  <line x1=\"21\" y1=\"40.5\" x2=\"159\" y2=\"40.5\" stroke=\"").append(secondary).append("\" stroke-width=\"0.6\"/>\n");
            } else {
                svg.append("  <line x1=\"21\" y1=\"38\" x2=\"159\" y2=\"38\" stroke=\"").append(accent).append("\" stroke-width=\"1.1\"/>\n");
            }
        }

        // Date & recipient block (1-inch visual margin representation)
        svg.append("  <rect x=\"21\" y=\"50\" width=\"42\" height=\"3\" rx=\"1.5\" fill=\"#64748B\"/>\n");
        svg.append("  <rect x=\"21\" y=\"60\" width=\"56\" height=\"3\" rx=\"1.5\" fill=\"#334155\"/>\n");
        svg.append("  <rect x=\"21\" y=\"65\" width=\"68\" height=\"3\" rx=\"1.5\" fill=\"#64748B\"/>\n");
        svg.append("  <rect x=\"21\" y=\"70\" width=\"52\" height=\"3\" rx=\"1.5\" fill=\"#64748B\"/>\n");

        // Salutation
        svg.append("  <rect x=\"21\" y=\"83\" width=\"64\" height=\"3.5\" rx=\"1.5\" fill=\"").append(secondary).append("\"/>\n");

        // Body paragraphs
        int y = 95;
        for (int p = 0; p < 3; p++) {
            svg.append("  <rect x=\"21\" y=\"").append(y).append("\" width=\"138\" height=\"2.8\" rx=\"1.4\" fill=\"#CBD5E1\"/>\n");
            svg.append("  <rect x=\"21\" y=\"").append(y + 5.5).append("\" width=\"132\" height=\"2.8\" rx=\"1.4\" fill=\"#CBD5E1\"/>\n");
            svg.append("  <rect x=\"21\" y=\"").append(y + 11).append("\" width=\"136\" height=\"2.8\" rx=\"1.4\" fill=\"#CBD5E1\"/>\n");
            svg.append("  <rect x=\"21\" y=\"").append(y + 16.5).append("\" width=\"100\" height=\"2.8\" rx=\"1.4\" fill=\"#CBD5E1\"/>\n");
            y += 28;
        }

        // Closing + Signature
        svg.append("  <rect x=\"21\" y=\"188\" width=\"34\" height=\"3\" rx=\"1.5\" fill=\"#64748B\"/>\n");
        svg.append("  <rect x=\"21\" y=\"198\" width=\"62\" height=\"4\" rx=\"1.5\" fill=\"").append(secondary).append("\"/>\n");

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
