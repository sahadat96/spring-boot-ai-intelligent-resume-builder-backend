package com.opticareer.app.modules.resume.rendering;

import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.modules.resume.domain.ResumeContent.*;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.Density;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.DividerStyle;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.HeaderAlignment;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.TemplateDefinition;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.TemplateStyle;
import com.opticareer.app.shared.error.DomainException;
import com.opticareer.app.shared.error.ErrorCode;
import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.*;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.interactive.action.PDActionURI;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink;
import org.apache.pdfbox.pdmodel.interactive.annotation.PDBorderStyleDictionary;
import org.springframework.stereotype.Component;

/**
 * Pure-vector Apache PDFBox 3.0.3 ATS-safe PDF resume generator supporting all 6 curated templates.
 * Outputs strictly selectable single-column text in reading order, multi-page pagination,
 * template-accurate accent geometry, and clickable URI link annotations.
 */
@Component
public class PdfResumeRenderer {

    private static final float PAGE_WIDTH = PDRectangle.LETTER.getWidth();
    private static final float PAGE_HEIGHT = PDRectangle.LETTER.getHeight();
    private static final float BOTTOM_MARGIN = 44f;

    public byte[] render(ResumeContent rawContent, TemplateDefinition template) {
        ResumeContent content = rawContent != null ? rawContent.normalized() : ResumeContent.empty();
        TemplateDefinition resolved = template != null
            ? template
            : ResumeTemplateCatalog.resolveOrDefault(ResumeTemplateCatalog.DEFAULT_TEMPLATE_CODE);
        TemplateStyle style = resolved.style();

        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.getDocumentInformation().setTitle(
                (!content.contact().fullName().isBlank() ? content.contact().fullName() : "Resume")
                    + " - " + resolved.name()
            );
            doc.getDocumentInformation().setCreator("OptiCareer ATS Resume Builder");

            PdfCanvas canvas = new PdfCanvas(doc, style);
            renderHeader(canvas, content.contact(), style);

            for (String section : style.defaultSectionOrder()) {
                switch (section) {
                    case "SUMMARY" -> renderSummary(canvas, content.summary());
                    case "EXPERIENCE" -> renderExperience(canvas, content.experience());
                    case "PROJECTS" -> renderProjects(canvas, content.projects());
                    case "SKILLS" -> renderSkills(canvas, content.skills());
                    case "EDUCATION" -> renderEducation(canvas, content.education());
                    case "CERTIFICATIONS" -> renderCertifications(canvas, content.certifications());
                    default -> {}
                }
            }

            canvas.close();
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException(ErrorCode.INTERNAL_ERROR, "Failed generating PDF resume: " + e.getMessage());
        }
    }

    private void renderHeader(PdfCanvas c, Contact contact, TemplateStyle style) throws IOException {
        boolean centered = style.headerAlignment() == HeaderAlignment.CENTER;
        boolean banner = "TWO_TONE_BANNER".equals(style.layoutStyle());
        boolean leftStripe = "MODERN_ACCENT".equals(style.layoutStyle());
        boolean execTopRule = "EXECUTIVE_SERIF".equals(style.layoutStyle());

        String name = !contact.fullName().isBlank() ? contact.fullName() : "Candidate Name";
        List<String> contactTokens = ExportFormattingHelper.contactLineTokens(contact);

        if (banner) {
            float bannerHeight = 82f;
            c.drawFilledRect(0, PAGE_HEIGHT - bannerHeight, PAGE_WIDTH, bannerHeight, lighten(c.accentColor, 0.90f));
            c.drawFilledRect(0, PAGE_HEIGHT - bannerHeight - 3f, PAGE_WIDTH, 3f, c.accentColor);
            c.y = PAGE_HEIGHT - 34f;
        } else if (execTopRule) {
            c.drawFilledRect(c.margin, PAGE_HEIGHT - 28f, c.contentWidth, 2f, c.secondaryColor);
            c.y = PAGE_HEIGHT - 46f;
        }

        float textXOffset = leftStripe ? 10f : 0f;
        float stripeTopY = c.y + 12f;

        if (centered) {
            c.drawCenteredLine(name, c.headingBoldFont, style.nameFontSizePt(), c.secondaryColor);
            c.y -= (style.nameFontSizePt() * 0.85f);
            if (!contact.targetRoleTitle().isBlank()) {
                c.drawCenteredLine(contact.targetRoleTitle(), c.headingFont, style.bodyFontSizePt() + 1.2f, c.accentColor);
                c.y -= c.lineStep(style.bodyFontSizePt() + 2f);
            }
            if (!contactTokens.isEmpty()) {
                String contactLine = String.join("  |  ", contactTokens);
                c.drawCenteredWrapped(contactLine, c.bodyFont, style.bodyFontSizePt() - 0.6f, c.mutedColor);
            }
        } else {
            c.drawLineAt(c.margin + textXOffset, name, c.headingBoldFont, style.nameFontSizePt(), c.secondaryColor);
            c.y -= (style.nameFontSizePt() * 0.85f);
            if (!contact.targetRoleTitle().isBlank()) {
                c.drawLineAt(c.margin + textXOffset, contact.targetRoleTitle(), c.headingBoldFont, style.bodyFontSizePt() + 1.1f, c.accentColor);
                c.y -= c.lineStep(style.bodyFontSizePt() + 2f);
            }
            if (!contactTokens.isEmpty()) {
                c.drawWrappedAt(c.margin + textXOffset, c.contentWidth - textXOffset, String.join("  |  ", contactTokens), c.bodyFont, style.bodyFontSizePt() - 0.6f, c.mutedColor);
            }
        }

        if (leftStripe) {
            float stripeBottom = Math.max(c.y + 4f, PAGE_HEIGHT - 120f);
            c.drawFilledRect(c.margin, stripeBottom, 3.5f, Math.max(24f, stripeTopY - stripeBottom), c.accentColor);
        }

        // Add clickable PDF URI links subtly in footer/header metadata if valid URLs provided
        c.registerContactLinkIfPresent(contact.linkedinUrl());
        c.registerContactLinkIfPresent(contact.githubOrPortfolio());
        c.registerContactLinkIfPresent(contact.websiteUrl());

        if (banner) {
            c.y = Math.min(c.y, PAGE_HEIGHT - 96f);
        } else {
            c.y -= 4f;
            if (style.dividerStyle() == DividerStyle.DOUBLE_RULE) {
                c.drawRule(c.accentColor, 1.1f);
                c.y -= 2.5f;
                c.drawRule(c.secondaryColor, 0.5f);
                c.y -= 10f;
            } else {
                c.drawRule(c.accentColor, 0.9f);
                c.y -= 10f;
            }
        }
    }

    private void renderSummary(PdfCanvas c, String summary) throws IOException {
        if (summary == null || summary.isBlank()) return;
        c.renderSectionHeader("PROFESSIONAL SUMMARY");
        c.drawWrapped(summary, c.bodyFont, c.style.bodyFontSizePt(), c.textColor, 0f);
        c.y -= c.sectionGap();
    }

    private void renderExperience(PdfCanvas c, List<ExperienceItem> experience) throws IOException {
        if (experience == null || experience.isEmpty()) return;
        boolean hasAny = experience.stream().anyMatch(e -> !e.jobTitle().isBlank() || !e.company().isBlank() || !e.bullets().isEmpty());
        if (!hasAny) return;

        c.renderSectionHeader("EXPERIENCE");
        for (ExperienceItem item : experience) {
            if (item.jobTitle().isBlank() && item.company().isBlank() && item.bullets().isEmpty()) continue;
            c.ensureSpace(38f);
            if (!item.jobTitle().isBlank()) {
                c.drawWrapped(item.jobTitle(), c.bodyBoldFont, c.style.bodyFontSizePt() + 0.4f, c.secondaryColor, 0f);
            }
            String sub = ExportFormattingHelper.formatExperienceSubtitle(item);
            if (!sub.isBlank()) {
                c.drawWrapped(sub, c.bodyItalicFont, c.style.bodyFontSizePt() - 0.3f, c.mutedColor, 0f);
            }
            for (String bullet : item.bullets()) {
                if (!bullet.isBlank()) {
                    c.drawBullet(bullet);
                }
            }
            c.y -= c.itemGap();
        }
        c.y -= (c.sectionGap() * 0.6f);
    }

    private void renderProjects(PdfCanvas c, List<ProjectItem> projects) throws IOException {
        if (projects == null || projects.isEmpty()) return;
        boolean hasAny = projects.stream().anyMatch(p -> !p.projectName().isBlank() || !p.bullets().isEmpty());
        if (!hasAny) return;

        c.renderSectionHeader("PROJECTS");
        for (ProjectItem p : projects) {
            if (p.projectName().isBlank() && p.bullets().isEmpty()) continue;
            c.ensureSpace(34f);
            String titleLine = p.projectName() + (!p.projectLink().isBlank() ? "  (" + p.projectLink() + ")" : "");
            c.drawWrapped(titleLine, c.bodyBoldFont, c.style.bodyFontSizePt() + 0.3f, c.secondaryColor, 0f);
            String sub = ExportFormattingHelper.formatProjectSubtitle(p);
            if (!sub.isBlank()) {
                c.drawWrapped(sub, c.bodyItalicFont, c.style.bodyFontSizePt() - 0.3f, c.mutedColor, 0f);
            }
            if (!p.summary().isBlank()) {
                c.drawWrapped(p.summary(), c.bodyFont, c.style.bodyFontSizePt(), c.textColor, 0f);
            }
            for (String bullet : p.bullets()) {
                if (!bullet.isBlank()) c.drawBullet(bullet);
            }
            if (!p.toolsAndSkills().isEmpty()) {
                c.drawWrapped("Technologies: " + String.join(", ", p.toolsAndSkills()), c.bodyItalicFont, c.style.bodyFontSizePt() - 0.4f, c.mutedColor, 8f);
            }
            c.y -= c.itemGap();
        }
        c.y -= (c.sectionGap() * 0.6f);
    }

    private void renderSkills(PdfCanvas c, SkillsSection skills) throws IOException {
        if (skills == null) return;
        String skillsLine = ExportFormattingHelper.formatSkillsLine(skills);
        String languagesLine = ExportFormattingHelper.formatLanguagesLine(skills);
        if (skillsLine.isBlank() && languagesLine.isBlank()) return;

        c.renderSectionHeader("SKILLS");
        if (!skillsLine.isBlank()) {
            c.drawWrapped(skillsLine, c.bodyFont, c.style.bodyFontSizePt(), c.textColor, 0f);
        }
        if (!languagesLine.isBlank()) {
            c.y -= 2f;
            c.drawWrapped("Languages: " + languagesLine, c.bodyFont, c.style.bodyFontSizePt() - 0.2f, c.mutedColor, 0f);
        }
        c.y -= c.sectionGap();
    }

    private void renderEducation(PdfCanvas c, List<EducationItem> education) throws IOException {
        if (education == null || education.isEmpty()) return;
        boolean hasAny = education.stream().anyMatch(ed -> !ed.degree().isBlank() || !ed.institution().isBlank());
        if (!hasAny) return;

        c.renderSectionHeader("EDUCATION");
        for (EducationItem ed : education) {
            if (ed.degree().isBlank() && ed.institution().isBlank()) continue;
            c.ensureSpace(32f);
            String title = ed.degree() + (!ed.fieldOfStudy().isBlank() ? " in " + ed.fieldOfStudy() : "");
            if (!title.isBlank()) {
                c.drawWrapped(title, c.bodyBoldFont, c.style.bodyFontSizePt() + 0.3f, c.secondaryColor, 0f);
            }
            String sub = ExportFormattingHelper.formatEducationSubtitle(ed);
            if (!sub.isBlank()) {
                c.drawWrapped(sub, c.bodyItalicFont, c.style.bodyFontSizePt() - 0.3f, c.mutedColor, 0f);
            }
            if (!ed.relevantCoursework().isEmpty()) {
                c.drawWrapped("Relevant Coursework: " + String.join(", ", ed.relevantCoursework()), c.bodyFont, c.style.bodyFontSizePt() - 0.2f, c.textColor, 0f);
            }
            if (!ed.thesisTitle().isBlank()) {
                c.drawWrapped("Thesis: " + ed.thesisTitle(), c.bodyFont, c.style.bodyFontSizePt() - 0.2f, c.textColor, 0f);
            }
            for (String ach : ed.achievements()) {
                if (!ach.isBlank()) c.drawBullet(ach);
            }
            c.y -= c.itemGap();
        }
        c.y -= (c.sectionGap() * 0.6f);
    }

    private void renderCertifications(PdfCanvas c, List<CertificationItem> certs) throws IOException {
        if (certs == null || certs.isEmpty()) return;
        boolean hasAny = certs.stream().anyMatch(cert -> !cert.name().isBlank());
        if (!hasAny) return;

        c.renderSectionHeader("CERTIFICATIONS");
        for (CertificationItem cert : certs) {
            if (cert.name().isBlank()) continue;
            String line = cert.name()
                + (!cert.issuer().isBlank() ? " - " + cert.issuer() : "")
                + (!cert.year().isBlank() ? " (" + cert.year() + ")" : "");
            c.drawBullet(line);
        }
        c.y -= c.sectionGap();
    }

    private static Color lighten(Color c, float ratioWhite) {
        int r = Math.min(255, Math.round(c.getRed() + (255 - c.getRed()) * ratioWhite));
        int g = Math.min(255, Math.round(c.getGreen() + (255 - c.getGreen()) * ratioWhite));
        int b = Math.min(255, Math.round(c.getBlue() + (255 - c.getBlue()) * ratioWhite));
        return new Color(r, g, b);
    }

    private static final class PdfCanvas {
        private final PDDocument doc;
        private final TemplateStyle style;
        private final float margin;
        private final float contentWidth;
        private final PDFont bodyFont;
        private final PDFont bodyBoldFont;
        private final PDFont bodyItalicFont;
        private final PDFont headingFont;
        private final PDFont headingBoldFont;
        private final Color accentColor;
        private final Color secondaryColor;
        private final Color textColor;
        private final Color mutedColor;

        private PDPage currentPage;
        private PDPageContentStream cs;
        private float y;

        PdfCanvas(PDDocument doc, TemplateStyle style) throws IOException {
            this.doc = doc;
            this.style = style;
            this.margin = switch (style.density()) {
                case COMPACT -> 38f;
                case SPACIOUS -> 52f;
                default -> 45f;
            };
            this.contentWidth = PAGE_WIDTH - (2 * margin);
            boolean serifBody = style.fontFamily().toLowerCase(Locale.ROOT).contains("times");
            boolean serifHead = style.headingFontFamily().toLowerCase(Locale.ROOT).contains("times");

            this.bodyFont = new PDType1Font(serifBody ? Standard14Fonts.FontName.TIMES_ROMAN : Standard14Fonts.FontName.HELVETICA);
            this.bodyBoldFont = new PDType1Font(serifBody ? Standard14Fonts.FontName.TIMES_BOLD : Standard14Fonts.FontName.HELVETICA_BOLD);
            this.bodyItalicFont = new PDType1Font(serifBody ? Standard14Fonts.FontName.TIMES_ITALIC : Standard14Fonts.FontName.HELVETICA_OBLIQUE);
            this.headingFont = new PDType1Font(serifHead ? Standard14Fonts.FontName.TIMES_ROMAN : Standard14Fonts.FontName.HELVETICA);
            this.headingBoldFont = new PDType1Font(serifHead ? Standard14Fonts.FontName.TIMES_BOLD : Standard14Fonts.FontName.HELVETICA_BOLD);

            this.accentColor = ExportFormattingHelper.parseHexColor(style.accentColor(), new Color(17, 24, 39));
            this.secondaryColor = ExportFormattingHelper.parseHexColor(style.secondaryColor(), new Color(30, 41, 59));
            this.textColor = ExportFormattingHelper.parseHexColor(style.textColor(), new Color(17, 24, 39));
            this.mutedColor = ExportFormattingHelper.parseHexColor(style.mutedColor(), new Color(75, 85, 99));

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

        void renderSectionHeader(String title) throws IOException {
            ensureSpace(28f);
            float hs = style.sectionHeadingSizePt();
            if (style.dividerStyle() == DividerStyle.ACCENT_BAR || style.dividerStyle() == DividerStyle.SOFT_TINT) {
                drawFilledRect(margin, y - 3f, contentWidth, hs + 5f, lighten(accentColor, 0.92f));
                drawLineAt(margin + 5f, title, headingBoldFont, hs, accentColor);
                y -= (hs + 9f);
            } else {
                drawLineAt(margin, title, headingBoldFont, hs, accentColor);
                y -= (hs * 0.45f);
                drawRule(style.dividerStyle() == DividerStyle.THIN_LINE ? new Color(203, 213, 225) : accentColor, 0.7f);
                y -= lineStep(hs);
            }
        }

        void drawBullet(String text) throws IOException {
            String safe = sanitizeForFont(text, bodyFont);
            if (safe.isBlank()) return;
            List<String> lines = wrapLines(safe, bodyFont, style.bodyFontSizePt(), contentWidth - 14f);
            float step = lineStep(style.bodyFontSizePt());
            for (int i = 0; i < lines.size(); i++) {
                ensureSpace(step + 2f);
                if (i == 0) {
                    drawLineAt(margin + 4f, "-", bodyBoldFont, style.bodyFontSizePt(), accentColor);
                }
                drawLineAt(margin + 14f, lines.get(i), bodyFont, style.bodyFontSizePt(), textColor);
                y -= step;
            }
        }

        void drawWrapped(String text, PDFont font, float size, Color color, float indent) throws IOException {
            drawWrappedAt(margin + indent, contentWidth - indent, text, font, size, color);
        }

        void drawWrappedAt(float x, float maxWidth, String text, PDFont font, float size, Color color) throws IOException {
            String safe = sanitizeForFont(text, font);
            if (safe.isBlank()) return;
            List<String> lines = wrapLines(safe, font, size, maxWidth);
            float step = lineStep(size);
            for (String line : lines) {
                ensureSpace(step + 2f);
                drawLineAt(x, line, font, size, color);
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

        void registerContactLinkIfPresent(String rawUrl) throws IOException {
            String normalized = ExportFormattingHelper.normalizeHttpsUrl(rawUrl);
            if (normalized == null || currentPage == null) return;
            PDAnnotationLink link = new PDAnnotationLink();
            PDBorderStyleDictionary border = new PDBorderStyleDictionary();
            border.setWidth(0f);
            link.setBorderStyle(border);
            PDRectangle rect = new PDRectangle(margin, Math.max(y, PAGE_HEIGHT - 110f), 120f, 12f);
            link.setRectangle(rect);
            PDActionURI action = new PDActionURI();
            action.setURI(normalized);
            link.setAction(action);
            currentPage.getAnnotations().add(link);
        }

        float lineStep(float fontSize) {
            return switch (style.density()) {
                case COMPACT -> fontSize + 3.2f;
                case SPACIOUS -> fontSize + 5.0f;
                default -> fontSize + 4.0f;
            };
        }

        float sectionGap() {
            return switch (style.density()) {
                case COMPACT -> 7f;
                case SPACIOUS -> 11f;
                default -> 9f;
            };
        }

        float itemGap() {
            return style.density() == Density.COMPACT ? 3.5f : 5.5f;
        }

        private List<String> wrapLines(String text, PDFont font, float size, float maxWidth) throws IOException {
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

        private float stringWidth(String text, PDFont font, float size) throws IOException {
            return font.getStringWidth(text) / 1000f * size;
        }

        private String sanitizeForFont(String raw, PDFont font) {
            if (raw == null || raw.isEmpty()) return "";
            String replaced = raw
                .replace('\u2018', '\'')
                .replace('\u2019', '\'')
                .replace('\u201C', '"')
                .replace('\u201D', '"')
                .replace('\u2013', '-')
                .replace('\u2014', '-')
                .replace('\u00A0', ' ')
                .replace('\u2022', '-')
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
                    if (cp >= 32) out.append(' ');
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
