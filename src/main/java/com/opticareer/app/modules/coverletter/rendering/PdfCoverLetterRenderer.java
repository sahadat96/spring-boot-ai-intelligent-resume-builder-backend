package com.opticareer.app.modules.coverletter.rendering;

import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog.CoverLetterTemplateDefinition;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog.CoverLetterTemplateStyle;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.DividerStyle;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.HeaderAlignment;
import com.opticareer.app.modules.resume.rendering.ExportFormattingHelper;
import com.opticareer.app.shared.error.DomainException;
import com.opticareer.app.shared.error.ErrorCode;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.springframework.stereotype.Component;

/**
 * ATS-safe, linear-reading-order Cover Letter PDF renderer built on Apache PDFBox.
 *
 * <p>Baseline formatting standard applied consistently across ALL 5 templates:
 * US Letter (8.5 × 11 in), 1-inch (72 pt) margins on all sides, Calibri (embedded via system Calibri/Carlito
 * or bundled SIL-OFL Lato fallback), 22 pt bold name, 10 pt contact details, 11 pt body text,
 * 1.15 line spacing, 8 pt paragraph spacing, left-aligned letter text, and 1-page maximum with
 * automatic subtle tightening when content slightly exceeds 350 words.
 */
@Component
public class PdfCoverLetterRenderer {

    public static final float PAGE_WIDTH = PDRectangle.LETTER.getWidth();   // 612 pt (8.5 in)
    public static final float PAGE_HEIGHT = PDRectangle.LETTER.getHeight(); // 792 pt (11 in)
    public static final float MARGIN_PT = CoverLetterTemplateCatalog.STANDARD_MARGIN_PT; // 72 pt (1 in)
    private static final float CONTENT_WIDTH = PAGE_WIDTH - (2f * MARGIN_PT);            // 468 pt (6.5 in)
    private static final float USABLE_HEIGHT = PAGE_HEIGHT - (2f * MARGIN_PT);           // 648 pt (9.0 in)

    record LayoutMetrics(
        float nameSize,
        float contactSize,
        float bodySize,
        float lineSpacing,
        float paraGap,
        float sectionGap,
        float headerGap,
        float sigGap,
        float nameToContactGap,
        float contactToRuleGap
    ) {}

    private static final List<LayoutMetrics> FIT_TIERS = List.of(
        // Tier 0: Exact client-approved baseline (250–350 words comfortably fits here)
        new LayoutMetrics(22.0f, 10.0f, 11.0f, 1.15f, 8.0f, 8.0f, 14.0f, 10.0f, 5.0f, 7.0f),
        // Tier 1: Slight tightening (~355–410 words)
        new LayoutMetrics(21.0f, 9.5f, 10.5f, 1.12f, 6.5f, 6.5f, 12.0f, 8.0f, 4.5f, 6.0f),
        // Tier 2: Moderate tightening (~410–470 words)
        new LayoutMetrics(20.0f, 9.5f, 10.0f, 1.09f, 5.5f, 5.5f, 10.0f, 6.0f, 4.0f, 5.5f),
        // Tier 3: Compact tightening (~470–540 words)
        new LayoutMetrics(19.0f, 9.0f, 9.5f, 1.06f, 4.5f, 4.5f, 8.0f, 5.0f, 3.5f, 5.0f),
        // Tier 4: Maximum 1-page tightening (~540–620 words)
        new LayoutMetrics(18.0f, 9.0f, 9.0f, 1.04f, 3.5f, 3.5f, 7.0f, 4.0f, 3.0f, 4.5f)
    );

    public byte[] render(CoverLetterContent rawContent, CoverLetterTemplateDefinition template) {
        CoverLetterContent content = rawContent != null ? rawContent.normalized() : CoverLetterContent.empty();
        CoverLetterTemplateDefinition resolved = template != null
            ? template
            : CoverLetterTemplateCatalog.resolveOrDefault(CoverLetterTemplateCatalog.DEFAULT_TEMPLATE_CODE);
        CoverLetterTemplateStyle style = resolved.style();

        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CoverLetterPdfFonts.LoadedFonts fonts = CoverLetterPdfFonts.load(doc);
            LayoutMetrics metrics = selectBestFitTier(content, style, fonts);

            PdfCanvas canvas = new PdfCanvas(doc, style, fonts, metrics);
            renderHeader(canvas, content, style, metrics);

            // Date (left-aligned)
            if (!content.date().isBlank()) {
                canvas.drawWrappedLeft(content.date(), fonts.regular(), metrics.bodySize(), canvas.textColor);
                canvas.y -= metrics.sectionGap();
            }

            // Recipient & structured Company block (left-aligned; recipient BOLD)
            List<String> companyLines = content.companyLines();
            boolean hasRecipientBlock = !content.recipient().isBlank() || !companyLines.isEmpty();
            if (hasRecipientBlock) {
                if (!content.recipient().isBlank()) {
                    canvas.drawWrappedLeft(content.recipient(), fonts.bold(), metrics.bodySize(), canvas.secondaryColor);
                }
                for (String companyLine : companyLines) {
                    canvas.drawWrappedLeft(companyLine, fonts.regular(), metrics.bodySize(), canvas.textColor);
                }
                canvas.y -= metrics.sectionGap();
            }

            // Salutation (left-aligned, bold)
            if (!content.salutation().isBlank()) {
                canvas.drawWrappedLeft(content.salutation(), fonts.bold(), metrics.bodySize(), canvas.secondaryColor);
                canvas.y -= metrics.paraGap();
            }

            // Body paragraphs (left-aligned, 1.15 line spacing, 8 pt after each paragraph)
            for (String paragraph : content.bodyParagraphs()) {
                canvas.drawWrappedLeft(paragraph, fonts.regular(), metrics.bodySize(), canvas.textColor);
                canvas.y -= metrics.paraGap();
            }

            // Closing & signature (kept together, left-aligned)
            float closingNeeded = (lineStep(metrics.bodySize(), metrics.lineSpacing()) * 2f) + metrics.sigGap() + 4f;
            canvas.ensureSpace(closingNeeded);
            canvas.y -= 2f;
            if (!content.closing().isBlank()) {
                canvas.drawWrappedLeft(content.closing(), fonts.regular(), metrics.bodySize(), canvas.textColor);
                canvas.y -= metrics.sigGap();
            }
            String signature = !content.fullName().isBlank() ? content.fullName() : "Candidate";
            canvas.drawWrappedLeft(signature, fonts.bold(), metrics.bodySize(), canvas.secondaryColor);

            canvas.close();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException(ErrorCode.INTERNAL_ERROR, "Failed generating Cover Letter PDF: " + e.getMessage());
        }
    }

    private LayoutMetrics selectBestFitTier(
            CoverLetterContent content,
            CoverLetterTemplateStyle style,
            CoverLetterPdfFonts.LoadedFonts fonts) throws IOException {
        for (LayoutMetrics tier : FIT_TIERS) {
            if (measureTotalHeight(content, style, fonts, tier) <= USABLE_HEIGHT) {
                return tier;
            }
        }
        return FIT_TIERS.get(FIT_TIERS.size() - 1);
    }

    private float measureTotalHeight(
            CoverLetterContent content,
            CoverLetterTemplateStyle style,
            CoverLetterPdfFonts.LoadedFonts fonts,
            LayoutMetrics m) throws IOException {
        float used = 0f;

        // Name (22 pt bold baseline occupies ~ascent below top margin + descent)
        String name = headerName(content, style);
        List<String> nameLines = wrapLines(sanitizeForFont(name, fonts.bold()), fonts.bold(), m.nameSize(), CONTENT_WIDTH);
        float nameAscent = m.nameSize() * 0.78f;
        float nameLineStep = m.nameSize() * 1.12f;
        used += nameAscent + Math.max(0, nameLines.size() - 1) * nameLineStep;

        // Contact line
        if (!content.contactTokens().isEmpty()) {
            String contactLine = String.join(" | ", content.contactTokens());
            List<String> contactLines = wrapLines(sanitizeForFont(contactLine, fonts.regular()), fonts.regular(), m.contactSize(), CONTENT_WIDTH);
            used += m.nameToContactGap() + (m.contactSize() * 0.85f) + Math.max(0, contactLines.size() - 1) * lineStep(m.contactSize(), m.lineSpacing());
        }

        // Divider + header gap
        float ruleThickness = style.dividerStyle() == DividerStyle.DOUBLE_RULE ? 4.5f : 1.5f;
        used += m.contactToRuleGap() + ruleThickness + m.headerGap();

        float bodyStep = lineStep(m.bodySize(), m.lineSpacing());

        // Date
        if (!content.date().isBlank()) {
            used += countWrappedLines(content.date(), fonts.regular(), m.bodySize()) * bodyStep + m.sectionGap();
        }

        // Recipient & company block
        List<String> companyLines = content.companyLines();
        if (!content.recipient().isBlank() || !companyLines.isEmpty()) {
            if (!content.recipient().isBlank()) {
                used += countWrappedLines(content.recipient(), fonts.bold(), m.bodySize()) * bodyStep;
            }
            for (String cl : companyLines) {
                used += countWrappedLines(cl, fonts.regular(), m.bodySize()) * bodyStep;
            }
            used += m.sectionGap();
        }

        // Salutation
        if (!content.salutation().isBlank()) {
            used += countWrappedLines(content.salutation(), fonts.bold(), m.bodySize()) * bodyStep + m.paraGap();
        }

        // Body paragraphs
        for (String p : content.bodyParagraphs()) {
            used += countWrappedLines(p, fonts.regular(), m.bodySize()) * bodyStep + m.paraGap();
        }

        // Closing + signature
        used += 2f;
        if (!content.closing().isBlank()) {
            used += countWrappedLines(content.closing(), fonts.regular(), m.bodySize()) * bodyStep + m.sigGap();
        }
        String sig = !content.fullName().isBlank() ? content.fullName() : "Candidate";
        used += countWrappedLines(sig, fonts.bold(), m.bodySize()) * bodyStep;

        return used;
    }

    private void renderHeader(
            PdfCanvas c,
            CoverLetterContent content,
            CoverLetterTemplateStyle style,
            LayoutMetrics m) throws IOException {
        boolean centered = style.headerAlignment() == HeaderAlignment.CENTER;
        boolean banner = "TWO_TONE_BANNER".equals(style.layoutStyle());
        boolean execTopRule = "EXECUTIVE_SERIF".equals(style.layoutStyle());

        String name = headerName(content, style);
        String safeName = sanitizeForFont(name, c.fonts.bold());
        List<String> nameLines = wrapLines(safeName, c.fonts.bold(), m.nameSize(), CONTENT_WIDTH);
        float nameAscent = m.nameSize() * 0.78f;
        float nameLineStep = m.nameSize() * 1.12f;

        String contactText = content.contactTokens().isEmpty() ? "" : String.join(" | ", content.contactTokens());
        List<String> contactLines = contactText.isBlank()
            ? List.of()
            : wrapLines(sanitizeForFont(contactText, c.fonts.regular()), c.fonts.regular(), m.contactSize(), CONTENT_WIDTH);
        float contactStep = lineStep(m.contactSize(), m.lineSpacing());

        // Precompute exact bottom of header band so Creative Professional banner always encloses wrapped contact lines
        float topY = PAGE_HEIGHT - MARGIN_PT;
        float nameFirstBaseline = topY - nameAscent;
        float lastNameBaseline = nameFirstBaseline - Math.max(0, nameLines.size() - 1) * nameLineStep;
        float lastContactBaseline = contactLines.isEmpty()
            ? lastNameBaseline
            : lastNameBaseline - m.nameToContactGap() - (m.contactSize() * 0.85f) - Math.max(0, contactLines.size() - 1) * contactStep;

        if (banner) {
            float bannerBottom = lastContactBaseline - m.contactToRuleGap();
            float bannerHeight = PAGE_HEIGHT - bannerBottom;
            c.drawFilledRect(0f, bannerBottom, PAGE_WIDTH, bannerHeight, lighten(c.accentColor, 0.90f));
            c.drawFilledRect(0f, bannerBottom - 2.5f, PAGE_WIDTH, 2.5f, c.accentColor);
        } else if (execTopRule) {
            c.drawFilledRect(MARGIN_PT, topY + 6f, CONTENT_WIDTH, 2f, c.secondaryColor);
        }

        // Draw Name
        c.y = nameFirstBaseline;
        for (int i = 0; i < nameLines.size(); i++) {
            if (centered) {
                c.drawCenteredLine(nameLines.get(i), c.fonts.bold(), m.nameSize(), c.secondaryColor);
            } else {
                c.drawLineAt(MARGIN_PT, nameLines.get(i), c.fonts.bold(), m.nameSize(), c.secondaryColor);
            }
            if (i < nameLines.size() - 1) {
                c.y -= nameLineStep;
            }
        }

        // Draw Contact Details
        if (!contactLines.isEmpty()) {
            c.y -= (m.nameToContactGap() + (m.contactSize() * 0.85f));
            for (int i = 0; i < contactLines.size(); i++) {
                if (centered) {
                    c.drawCenteredLine(contactLines.get(i), c.fonts.regular(), m.contactSize(), c.mutedColor);
                } else {
                    c.drawLineAt(MARGIN_PT, contactLines.get(i), c.fonts.regular(), m.contactSize(), c.mutedColor);
                }
                if (i < contactLines.size() - 1) {
                    c.y -= contactStep;
                }
            }
        }

        // Divider line & gap before Date
        c.y -= m.contactToRuleGap();
        if (banner) {
            c.y -= (2.5f + m.headerGap());
        } else if (style.dividerStyle() == DividerStyle.DOUBLE_RULE) {
            c.drawRule(c.accentColor, 1.2f);
            c.y -= 2.5f;
            c.drawRule(c.secondaryColor, 0.75f);
            c.y -= m.headerGap();
        } else if (style.dividerStyle() == DividerStyle.THIN_LINE) {
            c.drawRule(c.accentColor, 0.7f);
            c.y -= m.headerGap();
        } else {
            c.drawRule(c.accentColor, 1.1f);
            c.y -= m.headerGap();
        }
    }

    private static String headerName(CoverLetterContent content, CoverLetterTemplateStyle style) {
        String name = !content.fullName().isBlank() ? content.fullName() : "Candidate Name";
        return "ATS_MODERN_PRO".equals(style.layoutStyle()) ? name.toUpperCase(Locale.ROOT) : name;
    }

    private static float lineStep(float fontSize, float lineSpacing) {
        return fontSize * lineSpacing;
    }

    private static Color lighten(Color c, float ratioWhite) {
        int r = Math.min(255, Math.round(c.getRed() + (255 - c.getRed()) * ratioWhite));
        int g = Math.min(255, Math.round(c.getGreen() + (255 - c.getGreen()) * ratioWhite));
        int b = Math.min(255, Math.round(c.getBlue() + (255 - c.getBlue()) * ratioWhite));
        return new Color(r, g, b);
    }

    private static int countWrappedLines(String text, PDFont font, float size) throws IOException {
        String safe = sanitizeForFont(text, font);
        if (safe.isBlank()) return 0;
        return wrapLines(safe, font, size, CONTENT_WIDTH).size();
    }

    private static List<String> wrapLines(String text, PDFont font, float size, float maxWidth) throws IOException {
        List<String> lines = new ArrayList<>();
        for (String paragraph : text.split("\\R")) {
            String p = paragraph.strip();
            if (p.isEmpty()) continue;
            String[] words = p.split("\\s+");
            StringBuilder current = new StringBuilder();
            for (String w : words) {
                String candidate = current.isEmpty() ? w : current + " " + w;
                if (stringWidth(candidate, font, size) <= maxWidth || current.isEmpty()) {
                    current.setLength(0);
                    current.append(candidate);
                } else {
                    lines.add(current.toString());
                    current.setLength(0);
                    current.append(w);
                }
            }
            if (!current.isEmpty()) lines.add(current.toString());
        }
        return lines;
    }

    private static float stringWidth(String text, PDFont font, float size) throws IOException {
        if (text == null || text.isEmpty()) return 0f;
        return font.getStringWidth(text) / 1000f * size;
    }

    private static String sanitizeForFont(String raw, PDFont font) {
        if (raw == null || raw.isEmpty()) return "";
        String replaced = raw
            .replace('\u2018', '\'')
            .replace('\u2019', '\'')
            .replace('\u201C', '"')
            .replace('\u201D', '"')
            .replace('\u00A0', ' ')
            .replace('\r', ' ')
            .replace('\n', ' ')
            .replace('\t', ' ');

        StringBuilder out = new StringBuilder(replaced.length());
        for (int i = 0; i < replaced.length(); ) {
            int cp = replaced.codePointAt(i);
            int charCount = Character.charCount(cp);
            String ch = replaced.substring(i, i + charCount);
            try {
                font.encode(ch);
                out.append(ch);
            } catch (Exception ignored) {
                if (cp == 0x2013 || cp == 0x2014) out.append('-');
                else if (cp == 0x2022 || cp == 0x2981) out.append(' ');
                else if (cp >= 32 && cp < 0xE000) out.append(' ');
            }
            i += charCount;
        }
        return out.toString().replaceAll(" {2,}", " ").strip();
    }

    private static final class PdfCanvas {
        private final PDDocument doc;
        private final CoverLetterPdfFonts.LoadedFonts fonts;
        private final LayoutMetrics metrics;
        private final Color accentColor;
        private final Color secondaryColor;
        private final Color textColor;
        private final Color mutedColor;

        private PDPageContentStream cs;
        private float y;

        PdfCanvas(
                PDDocument doc,
                CoverLetterTemplateStyle style,
                CoverLetterPdfFonts.LoadedFonts fonts,
                LayoutMetrics metrics) throws IOException {
            this.doc = doc;
            this.fonts = fonts;
            this.metrics = metrics;
            this.accentColor = ExportFormattingHelper.parseHexColor(style.accentColor(), new Color(2, 132, 199));
            this.secondaryColor = ExportFormattingHelper.parseHexColor(style.secondaryColor(), new Color(15, 23, 42));
            this.textColor = ExportFormattingHelper.parseHexColor(style.textColor(), new Color(30, 41, 59));
            this.mutedColor = ExportFormattingHelper.parseHexColor(style.mutedColor(), new Color(71, 85, 105));
            newPage();
        }

        private void newPage() throws IOException {
            if (cs != null) cs.close();
            PDPage page = new PDPage(PDRectangle.LETTER);
            doc.addPage(page);
            cs = new PDPageContentStream(doc, page);
            y = PAGE_HEIGHT - MARGIN_PT;
        }

        void ensureSpace(float neededPt) throws IOException {
            if (y - neededPt < MARGIN_PT) {
                newPage();
            }
        }

        void drawWrappedLeft(String text, PDFont font, float size, Color color) throws IOException {
            String safe = sanitizeForFont(text, font);
            if (safe.isBlank()) return;
            List<String> lines = wrapLines(safe, font, size, CONTENT_WIDTH);
            float step = lineStep(size, metrics.lineSpacing());
            for (String line : lines) {
                ensureSpace(size * 0.4f);
                drawLineAt(MARGIN_PT, line, font, size, color);
                y -= step;
            }
        }

        void drawCenteredLine(String text, PDFont font, float size, Color color) throws IOException {
            String safe = sanitizeForFont(text, font);
            float width = stringWidth(safe, font, size);
            float x = Math.max(MARGIN_PT, (PAGE_WIDTH - width) / 2f);
            drawLineAt(x, safe, font, size, color);
        }

        void drawLineAt(float x, String text, PDFont font, float size, Color color) throws IOException {
            String safe = sanitizeForFont(text, font);
            if (safe.isBlank()) return;
            cs.beginText();
            cs.setFont(font, size);
            cs.setNonStrokingColor(color);
            cs.newLineAtOffset(x, y);
            cs.showText(safe);
            cs.endText();
        }

        void drawRule(Color color, float lineWidth) throws IOException {
            cs.setStrokingColor(color);
            cs.setLineWidth(lineWidth);
            cs.moveTo(MARGIN_PT, y);
            cs.lineTo(PAGE_WIDTH - MARGIN_PT, y);
            cs.stroke();
        }

        void drawFilledRect(float x, float rectY, float width, float height, Color color) throws IOException {
            cs.setNonStrokingColor(color);
            cs.addRect(x, rectY, width, height);
            cs.fill();
        }

        void close() throws IOException {
            if (cs != null) cs.close();
        }
    }
}
