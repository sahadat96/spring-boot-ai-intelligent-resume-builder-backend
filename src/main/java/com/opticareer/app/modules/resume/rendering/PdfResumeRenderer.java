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
 * Pure-vector Apache PDFBox 3.0.3 ATS-safe PDF resume generator supporting all curated templates,
 * including exact flagship rendering for {@code ATS_MODERN_PROFESSIONAL} (centered uppercase navy header,
 * 2-column categorized skills, right-aligned experience dates, round bullets, and running page footers).
 */
@Component
public class PdfResumeRenderer {

    private static final float PAGE_WIDTH = PDRectangle.LETTER.getWidth();
    private static final float PAGE_HEIGHT = PDRectangle.LETTER.getHeight();
    private static final float BOTTOM_MARGIN = 48f;

    public byte[] render(ResumeContent rawContent, TemplateDefinition template) {
        ResumeContent content = rawContent != null ? rawContent.normalized() : ResumeContent.empty();
        TemplateDefinition resolved = template != null
            ? template
            : ResumeTemplateCatalog.resolveOrDefault(ResumeTemplateCatalog.DEFAULT_TEMPLATE_CODE);
        TemplateStyle style = resolved.style();
        boolean isAtsModernPro = "ATS_MODERN_PRO".equals(style.layoutStyle());

        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            doc.getDocumentInformation().setTitle(
                (!content.contact().fullName().isBlank() ? content.contact().fullName() : "Resume")
                    + " - " + resolved.name()
            );
            doc.getDocumentInformation().setCreator("OptiCareer ATS Resume Builder");

            PdfCanvas canvas = new PdfCanvas(doc, style);
            renderHeader(canvas, content.contact(), content.careerTarget(), style, isAtsModernPro);

            for (String section : style.defaultSectionOrder()) {
                switch (section) {
                    case "SUMMARY" -> renderSummary(canvas, content.summary(), isAtsModernPro);
                    case "SKILLS" -> renderSkills(canvas, content.skills(), isAtsModernPro);
                    case "EXPERIENCE" -> renderExperience(canvas, content.experience(), isAtsModernPro);
                    case "PROJECTS" -> renderProjects(canvas, content.projects(), isAtsModernPro);
                    case "CERTIFICATIONS" -> renderCertifications(canvas, content.certifications());
                    case "EDUCATION" -> renderEducation(canvas, content.education(), isAtsModernPro);
                    case "TRAINING" -> renderTraining(canvas, content.professionalTraining());
                    default -> {}
                }
            }

            canvas.close();
            if (isAtsModernPro) {
                renderPageFooters(doc, canvas, ExportFormattingHelper.buildFooterPrefix(content));
            }
            doc.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException(ErrorCode.INTERNAL_ERROR, "Failed generating PDF resume: " + e.getMessage());
        }
    }

    private void renderHeader(PdfCanvas c, Contact contact, CareerTarget target, TemplateStyle style, boolean isAtsModernPro) throws IOException {
        boolean centered = style.headerAlignment() == HeaderAlignment.CENTER;
        boolean banner = "TWO_TONE_BANNER".equals(style.layoutStyle());
        boolean leftStripe = "MODERN_ACCENT".equals(style.layoutStyle());
        boolean execTopRule = "EXECUTIVE_SERIF".equals(style.layoutStyle());

        String name = !contact.fullName().isBlank() ? contact.fullName() : "Candidate Name";
        if (isAtsModernPro) name = name.toUpperCase(Locale.ROOT);
        String rawRole = !contact.targetRoleTitle().isBlank()
            ? contact.targetRoleTitle()
            : (target != null && !target.targetRole().isBlank() ? target.targetRole() : "");
        String headline = isAtsModernPro && !rawRole.isBlank()
            ? rawRole.toUpperCase(Locale.ROOT)
            : rawRole;

        List<String> contactTokens = ExportFormattingHelper.contactLineTokens(contact);

        if (banner) {
            float bannerHeight = !headline.isBlank() ? 96f : 84f;
            c.drawFilledRect(0, PAGE_HEIGHT - bannerHeight, PAGE_WIDTH, bannerHeight, lighten(c.accentColor, 0.90f));
            c.drawFilledRect(0, PAGE_HEIGHT - bannerHeight - 3f, PAGE_WIDTH, 3f, c.accentColor);
            c.y = PAGE_HEIGHT - 32f;
        } else if (execTopRule) {
            c.drawFilledRect(c.margin, PAGE_HEIGHT - 28f, c.contentWidth, 2f, c.secondaryColor);
            c.y = PAGE_HEIGHT - 46f;
        } else if (isAtsModernPro) {
            c.y = PAGE_HEIGHT - 42f;
        }

        float textXOffset = leftStripe ? 10f : 0f;
        float stripeTopY = c.y + 12f;

        if (centered) {
            c.drawCenteredLine(name, c.headingBoldFont, style.nameFontSizePt(), c.secondaryColor);
            c.y -= (style.nameFontSizePt() * 0.80f);
            if (!headline.isBlank()) {
                c.drawCenteredLine(headline, isAtsModernPro ? c.headingBoldFont : c.headingFont, style.bodyFontSizePt() + 1.1f, c.accentColor);
                c.y -= c.lineStep(style.bodyFontSizePt() + 1.5f);
            }
            if (!contactTokens.isEmpty()) {
                c.drawCenteredWrapped(String.join(" | ", contactTokens), c.bodyFont, style.bodyFontSizePt(), c.textColor);
            }
        } else {
            c.drawLineAt(c.margin + textXOffset, name, c.headingBoldFont, style.nameFontSizePt(), c.secondaryColor);
            c.y -= (style.nameFontSizePt() * 0.85f);
            if (!headline.isBlank()) {
                Color headlineColor = banner ? c.accentColor : c.accentColor;
                c.drawLineAt(c.margin + textXOffset, headline, c.headingBoldFont, style.bodyFontSizePt() + 1.1f, headlineColor);
                c.y -= c.lineStep(style.bodyFontSizePt() + 2f);
            }
            if (!contactTokens.isEmpty()) {
                c.drawWrappedAt(c.margin + textXOffset, c.contentWidth - textXOffset, String.join(" | ", contactTokens), c.bodyFont, style.bodyFontSizePt() - 0.3f, c.mutedColor);
            }
        }

        if (leftStripe) {
            float stripeBottom = Math.max(c.y + 4f, PAGE_HEIGHT - 120f);
            c.drawFilledRect(c.margin, stripeBottom, 3.5f, Math.max(24f, stripeTopY - stripeBottom), c.accentColor);
        }

        c.registerContactLinkIfPresent(contact.linkedinUrl());
        c.registerContactLinkIfPresent(contact.githubOrPortfolio());
        c.registerContactLinkIfPresent(contact.websiteUrl());

        if (banner) {
            float bannerHeight = !headline.isBlank() ? 96f : 84f;
            c.y = PAGE_HEIGHT - bannerHeight - 3f - 24f;
        } else {
            c.y -= isAtsModernPro ? 2f : 4f;
            if (style.dividerStyle() == DividerStyle.DOUBLE_RULE) {
                c.drawRule(c.accentColor, 1.1f);
                c.y -= 2.5f;
                c.drawRule(c.secondaryColor, 0.5f);
                c.y -= 10f;
            } else {
                c.drawRule(c.accentColor, isAtsModernPro ? 1.25f : 0.9f);
                c.y -= isAtsModernPro ? 13f : 10f;
            }
        }
    }

    private void renderSummary(PdfCanvas c, String summary, boolean isAtsModernPro) throws IOException {
        if (summary == null || summary.isBlank()) return;
        String title = "TWO_TONE_BANNER".equals(c.style.layoutStyle()) ? "SUMMARY" : "PROFESSIONAL SUMMARY";
        c.renderSectionHeader(title, isAtsModernPro);
        c.drawWrapped(summary, c.bodyFont, c.style.bodyFontSizePt(), c.textColor, 0f);
        c.y -= c.sectionGap();
    }

    private void renderSkills(PdfCanvas c, SkillsSection skills, boolean isAtsModernPro) throws IOException {
        if (skills == null) return;
        if (isAtsModernPro) {
            List<SkillCategory> rows = ExportFormattingHelper.resolveSkillRows(skills);
            if (rows.isEmpty()) return;
            c.renderSectionHeader("TECHNICAL SKILLS", true);
            float leftColWidth = 114f;
            float rightX = c.margin + leftColWidth + 10f;
            float rightWidth = c.contentWidth - leftColWidth - 10f;
            float fontSize = c.style.bodyFontSizePt();
            float step = c.lineStep(fontSize);

            for (SkillCategory row : rows) {
                List<String> catLines = c.wrapLines(c.sanitizeForFont(row.category(), c.bodyBoldFont), c.bodyBoldFont, fontSize, leftColWidth);
                List<String> valLines = c.wrapLines(c.sanitizeForFont(row.items(), c.bodyFont), c.bodyFont, fontSize, rightWidth);
                int maxLines = Math.max(catLines.size(), valLines.size());
                c.ensureSpace(maxLines * step + 4f);

                float startY = c.y;
                for (int i = 0; i < maxLines; i++) {
                    c.y = startY - (i * step);
                    if (i < catLines.size()) {
                        c.drawLineAt(c.margin, catLines.get(i), c.bodyBoldFont, fontSize, c.secondaryColor);
                    }
                    if (i < valLines.size()) {
                        c.drawLineAt(rightX, valLines.get(i), c.bodyFont, fontSize, c.textColor);
                    }
                }
                c.y = startY - (maxLines * step) - 2f;
            }
            c.y -= c.sectionGap();
            return;
        }

        String skillsLine = ExportFormattingHelper.formatSkillsLine(skills);
        String languagesLine = ExportFormattingHelper.formatLanguagesLine(skills);
        if (skillsLine.isBlank() && languagesLine.isBlank()) return;

        c.renderSectionHeader("SKILLS", false);
        if (!skillsLine.isBlank()) {
            c.drawWrapped(skillsLine, c.bodyFont, c.style.bodyFontSizePt(), c.textColor, 0f);
        }
        if (!languagesLine.isBlank()) {
            c.y -= 2f;
            c.drawWrapped("Languages: " + languagesLine, c.bodyFont, c.style.bodyFontSizePt() - 0.2f, c.mutedColor, 0f);
        }
        c.y -= c.sectionGap();
    }

    private void renderExperience(PdfCanvas c, List<ExperienceItem> experience, boolean isAtsModernPro) throws IOException {
        if (experience == null || experience.isEmpty()) return;
        boolean hasAny = experience.stream().anyMatch(e -> !e.jobTitle().isBlank() || !e.company().isBlank() || !e.bullets().isEmpty());
        if (!hasAny) return;

        c.renderSectionHeader(isAtsModernPro ? "PROFESSIONAL EXPERIENCE" : "EXPERIENCE", isAtsModernPro);
        float fontSize = c.style.bodyFontSizePt();
        float step = c.lineStep(fontSize);

        for (ExperienceItem item : experience) {
            if (item.jobTitle().isBlank() && item.company().isBlank() && item.bullets().isEmpty()) continue;
            c.ensureSpace(40f);

            if (isAtsModernPro) {
                String titleAndCompany = item.jobTitle()
                    + (!item.company().isBlank() ? (!item.jobTitle().isBlank() ? " | " : "") + item.company() : "");
                String dateStr = ExportFormattingHelper.formatDates(
                    item.startMonth(), item.startYear(), item.endMonth(), item.endYear(), item.currentlyWorking()
                );

                float dateWidth = !dateStr.isBlank() ? c.stringWidth(c.sanitizeForFont(dateStr, c.bodyBoldFont), c.bodyBoldFont, fontSize) : 0f;
                float leftMaxWidth = dateWidth > 0 ? Math.max(220f, c.contentWidth - dateWidth - 16f) : c.contentWidth;
                List<String> headerLines = c.wrapLines(c.sanitizeForFont(titleAndCompany, c.bodyBoldFont), c.bodyBoldFont, fontSize + 0.3f, leftMaxWidth);

                float startY = c.y;
                if (!dateStr.isBlank()) {
                    c.drawLineAt(PAGE_WIDTH - c.margin - dateWidth, dateStr, c.bodyBoldFont, fontSize, c.secondaryColor);
                }
                for (int i = 0; i < headerLines.size(); i++) {
                    c.y = startY - (i * step);
                    c.drawLineAt(c.margin, headerLines.get(i), c.bodyBoldFont, fontSize + 0.3f, c.secondaryColor);
                }
                c.y = startY - (headerLines.size() * step);

                if (!item.location().isBlank()) {
                    c.drawWrapped(item.location(), c.bodyItalicFont, fontSize - 0.2f, c.mutedColor, 0f);
                }
                if (!item.contextNote().isBlank()) {
                    c.drawWrapped(item.contextNote(), c.bodyItalicFont, fontSize - 0.3f, c.textColor, 0f);
                }
            } else {
                String dates = ExportFormattingHelper.formatDates(
                    item.startMonth(), item.startYear(), item.endMonth(), item.endYear(), item.currentlyWorking()
                );
                float dateWidth = !dates.isBlank() ? c.stringWidth(c.sanitizeForFont(dates, c.bodyFont), c.bodyFont, fontSize - 0.5f) : 0f;
                float leftMaxWidth = dateWidth > 0 ? Math.max(200f, c.contentWidth - dateWidth - 12f) : c.contentWidth;

                if (!item.jobTitle().isBlank()) {
                    Color roleColor = "MODERN_ACCENT".equals(c.style.layoutStyle()) ? c.accentColor : c.secondaryColor;
                    float startY = c.y;
                    if (!dates.isBlank()) {
                        c.drawLineAt(PAGE_WIDTH - c.margin - dateWidth, dates, c.bodyFont, fontSize - 0.5f, c.mutedColor);
                    }
                    c.drawWrappedAt(c.margin, leftMaxWidth, item.jobTitle(), c.bodyBoldFont, fontSize + 0.4f, roleColor);
                } else if (!dates.isBlank()) {
                    c.drawWrapped(dates, c.bodyFont, fontSize - 0.5f, c.mutedColor, 0f);
                }

                String sub = ExportFormattingHelper.formatExperienceCompanyAndLocation(item);
                if (!sub.isBlank()) {
                    c.drawWrapped(sub, c.bodyItalicFont, fontSize - 0.3f, c.mutedColor, 0f);
                }
                if (!item.contextNote().isBlank()) {
                    c.drawWrapped(item.contextNote(), c.bodyItalicFont, fontSize - 0.3f, c.mutedColor, 0f);
                }
            }

            for (String bullet : item.bullets()) {
                if (!bullet.isBlank()) c.drawBullet(bullet, isAtsModernPro);
            }
            c.y -= c.itemGap();
        }
        c.y -= (c.sectionGap() * 0.5f);
    }

    private void renderProjects(PdfCanvas c, List<ProjectItem> projects, boolean isAtsModernPro) throws IOException {
        if (projects == null || projects.isEmpty()) return;
        boolean hasAny = projects.stream().anyMatch(p -> !p.projectName().isBlank() || !p.bullets().isEmpty());
        if (!hasAny) return;

        c.renderSectionHeader(isAtsModernPro ? "SELECTED PROJECTS" : "PROJECTS", isAtsModernPro);
        float fontSize = c.style.bodyFontSizePt();

        for (ProjectItem p : projects) {
            if (p.projectName().isBlank() && p.bullets().isEmpty()) continue;
            c.ensureSpace(34f);

            if (isAtsModernPro) {
                String toolsStr = !p.toolsAndSkills().isEmpty() ? String.join(", ", p.toolsAndSkills()) : "";
                if (!toolsStr.isBlank()) {
                    c.drawInlineBoldThenItalic(p.projectName(), " | " + toolsStr, fontSize + 0.2f);
                } else {
                    c.drawWrapped(p.projectName(), c.bodyBoldFont, fontSize + 0.2f, c.secondaryColor, 0f);
                }
            } else {
                String titleLine = p.projectName() + (!p.projectLink().isBlank() ? "  (" + p.projectLink() + ")" : "");
                c.drawWrapped(titleLine, c.bodyBoldFont, fontSize + 0.3f, c.secondaryColor, 0f);
                String sub = ExportFormattingHelper.formatProjectSubtitle(p);
                if (!sub.isBlank()) {
                    c.drawWrapped(sub, c.bodyItalicFont, fontSize - 0.3f, c.mutedColor, 0f);
                }
            }

            if (!p.summary().isBlank() && p.bullets().isEmpty()) {
                c.drawWrapped(p.summary(), c.bodyFont, fontSize, c.textColor, 0f);
            }
            for (String bullet : p.bullets()) {
                if (!bullet.isBlank()) c.drawBullet(bullet, isAtsModernPro);
            }
            c.y -= isAtsModernPro ? 2.5f : c.itemGap();
        }
        c.y -= (c.sectionGap() * 0.5f);
    }

    private void renderCertifications(PdfCanvas c, List<CertificationItem> certs) throws IOException {
        if (certs == null || certs.isEmpty()) return;
        boolean hasAny = certs.stream().anyMatch(cert -> !cert.name().isBlank());
        if (!hasAny) return;

        c.renderSectionHeader("CERTIFICATIONS", "ATS_MODERN_PRO".equals(c.style.layoutStyle()));
        boolean isAtsModernPro = "ATS_MODERN_PRO".equals(c.style.layoutStyle());
        for (CertificationItem cert : certs) {
            if (cert.name().isBlank()) continue;
            String line = cert.name()
                + (!cert.issuer().isBlank() && !cert.name().contains(cert.issuer()) ? " - " + cert.issuer() : "")
                + (!cert.year().isBlank() ? " (" + cert.year() + ")" : "");
            c.drawBullet(line, isAtsModernPro);
        }
        c.y -= c.sectionGap();
    }

    private void renderEducation(PdfCanvas c, List<EducationItem> education, boolean isAtsModernPro) throws IOException {
        if (education == null || education.isEmpty()) return;
        boolean hasAny = education.stream().anyMatch(ed -> !ed.degree().isBlank() || !ed.institution().isBlank());
        if (!hasAny) return;

        c.renderSectionHeader("EDUCATION", isAtsModernPro);
        float fontSize = c.style.bodyFontSizePt();

        for (EducationItem ed : education) {
            if (ed.degree().isBlank() && ed.institution().isBlank()) continue;
            c.ensureSpace(28f);

            if (isAtsModernPro) {
                String singleLine = ExportFormattingHelper.formatEducationSingleLine(ed);
                if (!singleLine.isBlank()) {
                    String title = ExportFormattingHelper.formatEducationTitle(ed);
                    String rest = singleLine.startsWith(title) ? singleLine.substring(title.length()) : " | " + singleLine;
                    c.drawInlineBoldThenRegular(title, rest, fontSize);
                }
            } else {
                String title = ExportFormattingHelper.formatEducationTitle(ed);
                String sub = ExportFormattingHelper.formatEducationSubtitle(ed);
                if (!title.isBlank()) {
                    c.drawWrapped(title, c.bodyBoldFont, fontSize + 0.3f, c.secondaryColor, 0f);
                }
                if (!sub.isBlank()) {
                    c.drawWrapped(sub, c.bodyItalicFont, fontSize - 0.3f, c.mutedColor, 0f);
                }
            }
            if (!ed.relevantCoursework().isEmpty()) {
                c.drawWrapped("Relevant Coursework: " + String.join(", ", ed.relevantCoursework()), c.bodyFont, fontSize - 0.2f, c.textColor, 0f);
            }
            if (!ed.thesisTitle().isBlank()) {
                c.drawWrapped("Thesis: " + ed.thesisTitle(), c.bodyFont, fontSize - 0.2f, c.textColor, 0f);
            }
            for (String ach : ed.achievements()) {
                if (!ach.isBlank()) c.drawBullet(ach, isAtsModernPro);
            }
            c.y -= isAtsModernPro ? 2.5f : c.itemGap();
        }
        c.y -= (c.sectionGap() * 0.5f);
    }

    private void renderTraining(PdfCanvas c, List<String> training) throws IOException {
        if (training == null || training.isEmpty()) return;
        c.renderSectionHeader("PROFESSIONAL TRAINING", "ATS_MODERN_PRO".equals(c.style.layoutStyle()));
        c.drawWrapped(String.join(" \u2022 ", training), c.bodyFont, c.style.bodyFontSizePt(), c.textColor, 0f);
        c.y -= c.sectionGap();
    }

    private void renderPageFooters(PDDocument doc, PdfCanvas canvas, String prefix) throws IOException {
        int pageNum = 1;
        for (PDPage page : doc.getPages()) {
            try (PDPageContentStream fcs = new PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true)) {
                String safePrefix = canvas.sanitizeForFont(prefix, canvas.bodyFont) + " ";
                String numStr = String.valueOf(pageNum);
                float fontSize = 8.5f;
                float prefixWidth = canvas.stringWidth(safePrefix, canvas.bodyFont, fontSize);
                float numWidth = canvas.stringWidth(numStr, canvas.bodyBoldFont, fontSize);
                float totalWidth = prefixWidth + numWidth;
                float startX = Math.max(canvas.margin, (PAGE_WIDTH - totalWidth) / 2f);
                float footerY = 24f;

                fcs.beginText();
                fcs.setFont(canvas.bodyFont, fontSize);
                fcs.setNonStrokingColor(new Color(107, 114, 128));
                fcs.newLineAtOffset(startX, footerY);
                fcs.showText(safePrefix);
                fcs.endText();

                fcs.beginText();
                fcs.setFont(canvas.bodyBoldFont, fontSize);
                fcs.setNonStrokingColor(canvas.secondaryColor);
                fcs.newLineAtOffset(startX + prefixWidth, footerY);
                fcs.showText(numStr);
                fcs.endText();
            }
            pageNum++;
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
                default -> 44f;
            };
            this.contentWidth = PAGE_WIDTH - (2 * margin);
            boolean serifBody = style.fontFamily().toLowerCase(Locale.ROOT).contains("times");
            boolean serifHead = style.headingFontFamily().toLowerCase(Locale.ROOT).contains("times");

            this.bodyFont = new PDType1Font(serifBody ? Standard14Fonts.FontName.TIMES_ROMAN : Standard14Fonts.FontName.HELVETICA);
            this.bodyBoldFont = new PDType1Font(serifBody ? Standard14Fonts.FontName.TIMES_BOLD : Standard14Fonts.FontName.HELVETICA_BOLD);
            this.bodyItalicFont = new PDType1Font(serifBody ? Standard14Fonts.FontName.TIMES_ITALIC : Standard14Fonts.FontName.HELVETICA_OBLIQUE);
            this.headingFont = new PDType1Font(serifHead ? Standard14Fonts.FontName.TIMES_ROMAN : Standard14Fonts.FontName.HELVETICA);
            this.headingBoldFont = new PDType1Font(serifHead ? Standard14Fonts.FontName.TIMES_BOLD : Standard14Fonts.FontName.HELVETICA_BOLD);

            this.accentColor = ExportFormattingHelper.parseHexColor(style.accentColor(), new Color(30, 78, 121));
            this.secondaryColor = ExportFormattingHelper.parseHexColor(style.secondaryColor(), new Color(17, 24, 39));
            this.textColor = ExportFormattingHelper.parseHexColor(style.textColor(), new Color(31, 41, 55));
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

        void renderSectionHeader(String title, boolean solidAccentRule) throws IOException {
            ensureSpace(28f);
            float hs = style.sectionHeadingSizePt();
            if (style.dividerStyle() == DividerStyle.ACCENT_BAR) {
                // Silicon Valley: light tinted background box with solid 3.5pt left indicator strip
                Color tintBg = lighten(accentColor, 0.93f);
                drawFilledRect(margin, y - 3.5f, contentWidth, hs + 6f, tintBg);
                drawFilledRect(margin, y - 3.5f, 3.5f, hs + 6f, accentColor);
                drawLineAt(margin + 8f, title, headingBoldFont, hs, accentColor);
                y -= (hs + 10f);
            } else if (style.dividerStyle() == DividerStyle.SOFT_TINT) {
                // Creative Professional: soft tinted background pill covering content width
                float padX = 8f;
                float textWidth = stringWidth(sanitizeForFont(title, headingBoldFont), headingBoldFont, hs);
                float pillWidth = Math.min(contentWidth, textWidth + (padX * 2f));
                Color tintBg = lighten(accentColor, 0.90f);
                drawFilledRect(margin, y - 3.5f, pillWidth, hs + 6f, tintBg);
                drawLineAt(margin + padX, title, headingBoldFont, hs, accentColor);
                y -= (hs + 12f);
            } else if (style.dividerStyle() == DividerStyle.DOUBLE_RULE) {
                // Executive Luxury: Navy heading, 5.5pt gap below baseline, 1.2pt navy rule, 2.5pt gap, 0.75pt amber/gold rule, 8.0pt gap before first entry
                drawLineAt(margin, title, headingBoldFont, hs, accentColor);
                y -= 5.5f;
                drawRule(accentColor, 1.2f);
                y -= 2.5f;
                drawRule(secondaryColor, 0.75f);
                y -= 8.0f;
            } else if (style.dividerStyle() == DividerStyle.THIN_LINE) {
                // Minimal ATS: single plain dark slate hairline rule across content width
                drawLineAt(margin, title, headingBoldFont, hs, accentColor);
                y -= (hs * 0.40f);
                drawRule(accentColor, 0.5f);
                y -= lineStep(hs);
            } else {
                // ACCENT_LINE (ATS Modern Pro, Modern Professional): clean solid accent line
                drawLineAt(margin, title, headingBoldFont, hs, accentColor);
                y -= (hs * 0.40f);
                drawRule(accentColor, solidAccentRule ? 1.25f : 0.95f);
                y -= lineStep(hs);
            }
        }

        void drawBullet(String text, boolean blackDot) throws IOException {
            String safe = sanitizeForFont(text, bodyFont);
            if (safe.isBlank()) return;
            List<String> lines = wrapLines(safe, bodyFont, style.bodyFontSizePt(), contentWidth - 18f);
            float step = lineStep(style.bodyFontSizePt());
            for (int i = 0; i < lines.size(); i++) {
                ensureSpace(step + 2f);
                if (i == 0) {
                    drawLineAt(margin + 6f, "\u2022", bodyBoldFont, style.bodyFontSizePt() + 0.5f, blackDot ? secondaryColor : accentColor);
                }
                drawLineAt(margin + 17f, lines.get(i), bodyFont, style.bodyFontSizePt(), textColor);
                y -= step;
            }
        }

        void drawInlineBoldThenItalic(String boldPart, String italicPart, float fontSize) throws IOException {
            drawInlineMixed(boldPart, italicPart, bodyBoldFont, bodyItalicFont, secondaryColor, mutedColor, fontSize);
        }

        void drawInlineBoldThenRegular(String boldPart, String regularPart, float fontSize) throws IOException {
            drawInlineMixed(boldPart, regularPart, bodyBoldFont, bodyFont, secondaryColor, textColor, fontSize);
        }

        private void drawInlineMixed(
                String first, String second, PDFont firstFont, PDFont secondFont,
                Color firstColor, Color secondColor, float fontSize) throws IOException {
            String s1 = sanitizeForFont(first, firstFont);
            String s2 = sanitizeForFont(second, secondFont);
            if ((s1 + s2).isBlank()) return;

            float step = lineStep(fontSize);
            List<WordSpan> spans = new ArrayList<>();
            for (String w : s1.split("\\s+")) if (!w.isBlank()) spans.add(new WordSpan(w, firstFont, firstColor));
            for (String w : s2.split("\\s+")) if (!w.isBlank()) spans.add(new WordSpan(w, secondFont, secondColor));

            float curX = margin;
            ensureSpace(step + 2f);
            for (int i = 0; i < spans.size(); i++) {
                WordSpan ws = spans.get(i);
                float wordWidth = stringWidth(ws.word(), ws.font(), fontSize);
                float spaceWidth = stringWidth(" ", ws.font(), fontSize);
                if (curX > margin && curX + wordWidth > margin + contentWidth) {
                    y -= step;
                    ensureSpace(step + 2f);
                    curX = margin;
                }
                drawLineAt(curX, ws.word(), ws.font(), fontSize, ws.color());
                curX += wordWidth + spaceWidth;
            }
            y -= step;
        }

        private record WordSpan(String word, PDFont font, Color color) {}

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
                case COMPACT -> fontSize + 3.0f;
                case SPACIOUS -> fontSize + 5.0f;
                default -> fontSize + 3.6f;
            };
        }

        float sectionGap() {
            return switch (style.density()) {
                case COMPACT -> 6.5f;
                case SPACIOUS -> 11f;
                default -> 8f;
            };
        }

        float itemGap() {
            return style.density() == Density.COMPACT ? 3.5f : 4.5f;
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
