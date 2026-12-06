package com.opticareer.app.modules.coverletter.rendering;

import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog.CoverLetterTemplateDefinition;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog.CoverLetterTemplateStyle;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.Density;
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
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.springframework.stereotype.Component;

/**
 * ATS-safe, linear-reading-order Cover Letter PDF renderer built on Apache PDFBox.
 * Synchronized 1-to-1 with {@link CoverLetterTemplateCatalog} and {@link DocxCoverLetterRenderer}.
 */
@Component
public class PdfCoverLetterRenderer {

    private static final float PAGE_WIDTH = PDRectangle.LETTER.getWidth();
    private static final float PAGE_HEIGHT = PDRectangle.LETTER.getHeight();
    private static final float BOTTOM_MARGIN = 48f;

    public byte[] render(CoverLetterContent rawContent, CoverLetterTemplateDefinition template) {
        CoverLetterContent content = rawContent != null ? rawContent.normalized() : CoverLetterContent.empty();
        CoverLetterTemplateDefinition resolved = template != null
            ? template
            : CoverLetterTemplateCatalog.resolveOrDefault(CoverLetterTemplateCatalog.DEFAULT_TEMPLATE_CODE);
        CoverLetterTemplateStyle style = resolved.style();

        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PdfCanvas canvas = new PdfCanvas(doc, style);

            renderHeader(canvas, content, style);

            // Date
            if (!content.date().isBlank()) {
                canvas.drawWrapped(content.date(), canvas.bodyFont, style.bodyFontSizePt() - 0.3f, canvas.textColor);
                canvas.y -= 10f;
            }

            // Recipient & Company Block
            boolean hasRecipientBlock = !content.recipient().isBlank() || !content.companyLines().isEmpty();
            if (hasRecipientBlock) {
                if (!content.recipient().isBlank()) {
                    canvas.drawWrapped(content.recipient(), canvas.bodyBoldFont, style.bodyFontSizePt(), canvas.secondaryColor);
                }
                for (String companyLine : content.companyLines()) {
                    canvas.drawWrapped(companyLine, canvas.bodyFont, style.bodyFontSizePt(), canvas.textColor);
                }
                canvas.y -= 12f;
            }

            // Salutation
            if (!content.salutation().isBlank()) {
                canvas.drawWrapped(content.salutation(), canvas.bodyBoldFont, style.bodyFontSizePt(), canvas.secondaryColor);
                canvas.y -= 8f;
            }

            // Cover Body Paragraphs
            for (String paragraph : content.bodyParagraphs()) {
                canvas.drawWrapped(paragraph, canvas.bodyFont, style.bodyFontSizePt(), canvas.textColor);
                canvas.y -= 8f;
            }

            // Closing & Signature
            canvas.ensureSpace(44f);
            canvas.y -= 4f;
            if (!content.closing().isBlank()) {
                canvas.drawWrapped(content.closing(), canvas.bodyFont, style.bodyFontSizePt(), canvas.textColor);
                canvas.y -= 4f;
            }
            String signature = !content.fullName().isBlank() ? content.fullName() : "Candidate";
            canvas.drawWrapped(signature, canvas.bodyBoldFont, style.bodyFontSizePt(), canvas.secondaryColor);

            canvas.close();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException(ErrorCode.INTERNAL_ERROR, "Failed generating Cover Letter PDF: " + e.getMessage());
        }
    }

    private void renderHeader(PdfCanvas c, CoverLetterContent content, CoverLetterTemplateStyle style) throws IOException {
        boolean centered = style.headerAlignment() == HeaderAlignment.CENTER;
        boolean banner = "TWO_TONE_BANNER".equals(style.layoutStyle());
        boolean execTopRule = "EXECUTIVE_SERIF".equals(style.layoutStyle());
        boolean atsClassic = "ATS_MODERN_PRO".equals(style.layoutStyle());

        String name = !content.fullName().isBlank() ? content.fullName() : "Candidate Name";
        if (atsClassic) {
            name = name.toUpperCase(Locale.ROOT);
        }

        if (banner) {
            float bannerHeight = 80f;
            c.drawFilledRect(0, PAGE_HEIGHT - bannerHeight, PAGE_WIDTH, bannerHeight, lighten(c.accentColor, 0.90f));
            c.drawFilledRect(0, PAGE_HEIGHT - bannerHeight - 3f, PAGE_WIDTH, 3f, c.accentColor);
            c.y = PAGE_HEIGHT - 34f;
        } else if (execTopRule) {
            c.drawFilledRect(c.margin, PAGE_HEIGHT - 28f, c.contentWidth, 2f, c.secondaryColor);
            c.y = PAGE_HEIGHT - 48f;
        } else {
            c.y = PAGE_HEIGHT - 48f;
        }

        if (centered) {
            c.drawCenteredLine(name, c.headingBoldFont, style.nameFontSizePt(), c.secondaryColor);
            c.y -= (style.nameFontSizePt() * 0.85f);
            if (!content.contactTokens().isEmpty()) {
                c.drawCenteredWrapped(String.join(" | ", content.contactTokens()), c.bodyFont, style.bodyFontSizePt() - 0.8f, c.mutedColor);
            }
        } else {
            c.drawLineAt(c.margin, name, c.headingBoldFont, style.nameFontSizePt(), c.secondaryColor);
            c.y -= (style.nameFontSizePt() * 0.88f);
            if (!content.contactTokens().isEmpty()) {
                c.drawWrapped(String.join(" | ", content.contactTokens()), c.bodyFont, style.bodyFontSizePt() - 0.8f, c.mutedColor);
            }
        }

        if (banner) {
            c.y = PAGE_HEIGHT - 80f - 3f - 24f;
        } else {
            c.y -= 3f;
            if (style.dividerStyle() == DividerStyle.DOUBLE_RULE) {
                c.drawRule(c.accentColor, 1.2f);
                c.y -= 2.5f;
                c.drawRule(c.secondaryColor, 0.65f);
                c.y -= 18f;
            } else if (style.dividerStyle() == DividerStyle.THIN_LINE) {
                c.drawRule(c.accentColor, 0.6f);
                c.y -= 18f;
            } else {
                c.drawRule(c.accentColor, 1.1f);
                c.y -= 18f;
            }
        }
    }

    private static Color lighten(Color c, float ratioWhite) {
        int r = Math.min(255, Math.round(c.getRed() + (255 - c.getRed()) * ratioWhite));
        int g = Math.min(255, Math.round(c.getGreen() + (255 - c.getGreen()) * ratioWhite));
        int b = Math.min(255, Math.round(c.getBlue() + (255 - c.getBlue()) * ratioWhite));
        return new Color(r, g, b);
    }

    private static final class PdfCanvas {
        private final PDDocument doc;
        private final CoverLetterTemplateStyle style;
        private final float margin;
        private final float contentWidth;
        private final PDFont bodyFont;
        private final PDFont bodyBoldFont;
        private final PDFont headingBoldFont;
        private final Color accentColor;
        private final Color secondaryColor;
        private final Color textColor;
        private final Color mutedColor;

        private PDPage currentPage;
        private PDPageContentStream cs;
        private float y;

        PdfCanvas(PDDocument doc, CoverLetterTemplateStyle style) throws IOException {
            this.doc = doc;
            this.style = style;
            this.margin = style.density() == Density.SPACIOUS ? 56f : 50f;
            this.contentWidth = PAGE_WIDTH - (2 * margin);
            boolean serifBody = style.fontFamily().toLowerCase(Locale.ROOT).contains("times");
            boolean serifHead = style.headingFontFamily().toLowerCase(Locale.ROOT).contains("times");

            this.bodyFont = new PDType1Font(serifBody ? Standard14Fonts.FontName.TIMES_ROMAN : Standard14Fonts.FontName.HELVETICA);
            this.bodyBoldFont = new PDType1Font(serifBody ? Standard14Fonts.FontName.TIMES_BOLD : Standard14Fonts.FontName.HELVETICA_BOLD);
            this.headingBoldFont = new PDType1Font(serifHead ? Standard14Fonts.FontName.TIMES_BOLD : Standard14Fonts.FontName.HELVETICA_BOLD);

            this.accentColor = ExportFormattingHelper.parseHexColor(style.accentColor(), new Color(2, 132, 199));
            this.secondaryColor = ExportFormattingHelper.parseHexColor(style.secondaryColor(), new Color(15, 23, 42));
            this.textColor = ExportFormattingHelper.parseHexColor(style.textColor(), new Color(30, 41, 59));
            this.mutedColor = ExportFormattingHelper.parseHexColor(style.mutedColor(), new Color(71, 85, 105));

            newPage();
        }

        private void newPage() throws IOException {
            if (cs != null) cs.close();
            currentPage = new PDPage(PDRectangle.LETTER);
            doc.addPage(currentPage);
            cs = new PDPageContentStream(doc, currentPage);
            y = PAGE_HEIGHT - margin;
        }

        void ensureSpace(float neededPt) throws IOException {
            if (y - neededPt < BOTTOM_MARGIN) {
                newPage();
            }
        }

        void drawWrapped(String text, PDFont font, float size, Color color) throws IOException {
            String safe = sanitizeForFont(text, font);
            if (safe.isBlank()) return;
            List<String> lines = wrapLines(safe, font, size, contentWidth);
            float step = lineStep(size);
            for (String line : lines) {
                ensureSpace(step + 2f);
                drawLineAt(margin, line, font, size, color);
                y -= step;
            }
        }

        void drawCenteredWrapped(String text, PDFont font, float size, Color color) throws IOException {
            String safe = sanitizeForFont(text, font);
            if (safe.isBlank()) return;
            List<String> lines = wrapLines(safe, font, size, contentWidth);
            float step = lineStep(size);
            for (String line : lines) {
                ensureSpace(step + 2f);
                drawCenteredLine(line, font, size, color);
                y -= step;
            }
        }

        void drawCenteredLine(String text, PDFont font, float size, Color color) throws IOException {
            String safe = sanitizeForFont(text, font);
            float width = stringWidth(safe, font, size);
            float x = Math.max(margin, (PAGE_WIDTH - width) / 2f);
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
            cs.moveTo(margin, y);
            cs.lineTo(PAGE_WIDTH - margin, y);
            cs.stroke();
        }

        void drawFilledRect(float x, float rectY, float width, float height, Color color) throws IOException {
            cs.setNonStrokingColor(color);
            cs.addRect(x, rectY, width, height);
            cs.fill();
        }

        float lineStep(float fontSize) {
            return style.density() == Density.SPACIOUS ? fontSize + 5.2f : fontSize + 4.4f;
        }

        List<String> wrapLines(String text, PDFont font, float size, float maxWidth) throws IOException {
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

        float stringWidth(String text, PDFont font, float size) throws IOException {
            if (text == null || text.isEmpty()) return 0f;
            return font.getStringWidth(text) / 1000f * size;
        }

        String sanitizeForFont(String raw, PDFont font) {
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
                    else if (cp == 0x2022) out.append('-');
                    else if (cp >= 32) out.append(' ');
                }
                i += charCount;
            }
            return out.toString().strip();
        }

        void close() throws IOException {
            if (cs != null) cs.close();
        }
    }
}
