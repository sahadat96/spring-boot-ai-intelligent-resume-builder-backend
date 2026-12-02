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
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.List;
import java.util.Locale;
import org.apache.poi.xwpf.model.XWPFHeaderFooterPolicy;
import org.apache.poi.xwpf.usermodel.*;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.*;
import org.springframework.stereotype.Component;

/**
 * Editable Microsoft Word (.docx) resume generator using Apache POI XWPFDocument (OOXML).
 * Matches every template visually 1-to-1 with PdfResumeRenderer, including exact flagship rendering
 * for {@code ATS_MODERN_PROFESSIONAL} (centered uppercase navy header, 2-column skill grid,
 * right-aligned tab-stop experience dates, inline project/education formatting, and page footers).
 */
@Component
public class DocxResumeRenderer {

    private static final int CONTENT_WIDTH_TWIPS = 10656; // 7.4 inches inside 0.55" margins

    public byte[] render(ResumeContent rawContent, TemplateDefinition template) {
        ResumeContent content = rawContent != null ? rawContent.normalized() : ResumeContent.empty();
        TemplateDefinition resolved = template != null
            ? template
            : ResumeTemplateCatalog.resolveOrDefault(ResumeTemplateCatalog.DEFAULT_TEMPLATE_CODE);
        TemplateStyle style = resolved.style();
        boolean isAtsModernPro = "ATS_MODERN_PRO".equals(style.layoutStyle());

        String bodyFont = resolveWordFont(style.fontFamily());
        String headFont = resolveWordFont(style.headingFontFamily());
        String accentHex = stripHash(style.accentColor(), "1E4E79");
        String secondaryHex = stripHash(style.secondaryColor(), "111827");
        String textHex = stripHash(style.textColor(), "1F2937");
        String mutedHex = stripHash(style.mutedColor(), "4B5563");

        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            configureMargins(doc, style.density());

            renderHeader(doc, content.contact(), style, isAtsModernPro, bodyFont, headFont, accentHex, secondaryHex, textHex, mutedHex);

            for (String section : style.defaultSectionOrder()) {
                switch (section) {
                    case "SUMMARY" -> renderSummary(doc, content.summary(), style, isAtsModernPro, bodyFont, headFont, accentHex, textHex);
                    case "SKILLS" -> renderSkills(doc, content.skills(), style, isAtsModernPro, bodyFont, headFont, accentHex, secondaryHex, textHex, mutedHex);
                    case "EXPERIENCE" -> renderExperience(doc, content.experience(), style, isAtsModernPro, bodyFont, headFont, accentHex, secondaryHex, textHex, mutedHex);
                    case "PROJECTS" -> renderProjects(doc, content.projects(), style, isAtsModernPro, bodyFont, headFont, accentHex, secondaryHex, textHex, mutedHex);
                    case "CERTIFICATIONS" -> renderCertifications(doc, content.certifications(), style, headFont, bodyFont, accentHex, textHex);
                    case "EDUCATION" -> renderEducation(doc, content.education(), style, isAtsModernPro, bodyFont, headFont, accentHex, secondaryHex, textHex, mutedHex);
                    case "TRAINING" -> renderTraining(doc, content.professionalTraining(), style, bodyFont, headFont, accentHex, textHex);
                    default -> {}
                }
            }

            if (isAtsModernPro) {
                renderFooter(doc, content, bodyFont, mutedHex, secondaryHex);
            }

            doc.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException(ErrorCode.INTERNAL_ERROR, "Failed generating DOCX resume: " + e.getMessage());
        }
    }

    private void renderHeader(
            XWPFDocument doc, Contact contact, TemplateStyle style, boolean isAtsModernPro,
            String bodyFont, String headFont, String accentHex, String secondaryHex, String textHex, String mutedHex) {
        ParagraphAlignment align = style.headerAlignment() == HeaderAlignment.CENTER
            ? ParagraphAlignment.CENTER
            : ParagraphAlignment.LEFT;
        boolean banner = "TWO_TONE_BANNER".equals(style.layoutStyle());

        String name = !contact.fullName().isBlank() ? contact.fullName() : "Candidate Name";
        if (isAtsModernPro) name = name.toUpperCase(Locale.ROOT);
        String headline = isAtsModernPro && !contact.targetRoleTitle().isBlank()
            ? contact.targetRoleTitle().toUpperCase(Locale.ROOT)
            : contact.targetRoleTitle();

        XWPFParagraph nameP = doc.createParagraph();
        nameP.setAlignment(align);
        nameP.setSpacingBefore(0);
        nameP.setSpacingAfter(30);
        if (banner) applyShading(nameP, "ECFEFF");
        XWPFRun nameRun = nameP.createRun();
        nameRun.setFontFamily(headFont);
        nameRun.setFontSize(Math.round(style.nameFontSizePt()));
        nameRun.setBold(true);
        nameRun.setColor(secondaryHex);
        nameRun.setText(name);

        if (!headline.isBlank()) {
            XWPFParagraph roleP = doc.createParagraph();
            roleP.setAlignment(align);
            roleP.setSpacingBefore(0);
            roleP.setSpacingAfter(30);
            if (banner) applyShading(roleP, "ECFEFF");
            XWPFRun roleRun = roleP.createRun();
            roleRun.setFontFamily(headFont);
            roleRun.setFontSize(11);
            roleRun.setBold(true);
            roleRun.setColor(accentHex);
            roleRun.setText(headline);
        }

        List<String> tokens = ExportFormattingHelper.contactLineTokens(contact);
        if (!tokens.isEmpty()) {
            XWPFParagraph contactP = doc.createParagraph();
            contactP.setAlignment(align);
            contactP.setSpacingBefore(0);
            contactP.setSpacingAfter(100);
            applyBottomBorder(contactP, accentHex, isAtsModernPro ? 12 : 6);
            if (banner) applyShading(contactP, "ECFEFF");
            XWPFRun contactRun = contactP.createRun();
            contactRun.setFontFamily(bodyFont);
            contactRun.setFontSize(9);
            contactRun.setColor(isAtsModernPro ? textHex : mutedHex);
            contactRun.setText(String.join(" | ", tokens));
        }
    }

    private void renderSummary(
            XWPFDocument doc, String summary, TemplateStyle style, boolean isAtsModernPro,
            String bodyFont, String headFont, String accentHex, String textHex) {
        if (summary == null || summary.isBlank()) return;
        addSectionHeading(doc, "PROFESSIONAL SUMMARY", style, headFont, accentHex, isAtsModernPro);
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingAfter(90);
        XWPFRun r = p.createRun();
        r.setFontFamily(bodyFont);
        r.setFontSize(10);
        r.setColor(textHex);
        r.setText(summary);
    }

    private void renderSkills(
            XWPFDocument doc, SkillsSection skills, TemplateStyle style, boolean isAtsModernPro,
            String bodyFont, String headFont, String accentHex, String secondaryHex, String textHex, String mutedHex) {
        if (skills == null) return;
        if (isAtsModernPro) {
            List<SkillCategory> rows = ExportFormattingHelper.resolveSkillRows(skills);
            if (rows.isEmpty()) return;
            addSectionHeading(doc, "TECHNICAL SKILLS", style, headFont, accentHex, true);

            // Render 2-column layout cleanly with hanging-indent + left tab stop (zero table boxes/borders)
            for (SkillCategory sc : rows) {
                XWPFParagraph p = doc.createParagraph();
                p.setSpacingBefore(15);
                p.setSpacingAfter(25);
                p.setIndentationLeft(2700);
                p.setIndentationHanging(2700);
                addLeftTabStop(p, 2700);

                XWPFRun catRun = p.createRun();
                catRun.setFontFamily(bodyFont);
                catRun.setFontSize(9);
                catRun.setBold(true);
                catRun.setColor(secondaryHex);
                catRun.setText(sc.category());

                XWPFRun tabRun = p.createRun();
                tabRun.addTab();

                XWPFRun valRun = p.createRun();
                valRun.setFontFamily(bodyFont);
                valRun.setFontSize(9);
                valRun.setColor(textHex);
                valRun.setText(sc.items());
            }
            return;
        }

        String skillsLine = ExportFormattingHelper.formatSkillsLine(skills);
        String langsLine = ExportFormattingHelper.formatLanguagesLine(skills);
        if (skillsLine.isBlank() && langsLine.isBlank()) return;

        addSectionHeading(doc, "SKILLS", style, headFont, accentHex, false);
        if (!skillsLine.isBlank()) {
            XWPFParagraph p = doc.createParagraph();
            p.setSpacingAfter(50);
            XWPFRun r = p.createRun();
            r.setFontFamily(bodyFont);
            r.setFontSize(Math.round(style.bodyFontSizePt()));
            r.setColor(textHex);
            r.setText(skillsLine);
        }
        if (!langsLine.isBlank()) {
            XWPFParagraph lp = doc.createParagraph();
            lp.setSpacingAfter(80);
            XWPFRun lr = lp.createRun();
            lr.setFontFamily(bodyFont);
            lr.setFontSize(Math.round(style.bodyFontSizePt()));
            lr.setColor(mutedHex);
            lr.setText("Languages: " + langsLine);
        }
    }

    private void renderExperience(
            XWPFDocument doc, List<ExperienceItem> items, TemplateStyle style, boolean isAtsModernPro,
            String bodyFont, String headFont, String accentHex, String secondaryHex, String textHex, String mutedHex) {
        if (items == null || items.stream().noneMatch(e -> !e.jobTitle().isBlank() || !e.company().isBlank() || !e.bullets().isEmpty())) {
            return;
        }
        addSectionHeading(doc, isAtsModernPro ? "PROFESSIONAL EXPERIENCE" : "EXPERIENCE", style, headFont, accentHex, isAtsModernPro);
        for (ExperienceItem item : items) {
            if (item.jobTitle().isBlank() && item.company().isBlank() && item.bullets().isEmpty()) continue;

            if (isAtsModernPro) {
                String titleAndCompany = item.jobTitle()
                    + (!item.company().isBlank() ? (!item.jobTitle().isBlank() ? " | " : "") + item.company() : "");
                String dates = ExportFormattingHelper.formatDates(
                    item.startMonth(), item.startYear(), item.endMonth(), item.endYear(), item.currentlyWorking()
                );

                XWPFParagraph p = doc.createParagraph();
                p.setSpacingBefore(60);
                p.setSpacingAfter(10);
                addRightTabStop(p, CONTENT_WIDTH_TWIPS);

                XWPFRun leftRun = p.createRun();
                leftRun.setFontFamily(bodyFont);
                leftRun.setFontSize(10);
                leftRun.setBold(true);
                leftRun.setColor(secondaryHex);
                leftRun.setText(titleAndCompany);

                if (!dates.isBlank()) {
                    XWPFRun tabRun = p.createRun();
                    tabRun.addTab();
                    XWPFRun dateRun = p.createRun();
                    dateRun.setFontFamily(bodyFont);
                    dateRun.setFontSize(9);
                    dateRun.setBold(true);
                    dateRun.setColor(secondaryHex);
                    dateRun.setText(dates);
                }

                if (!item.location().isBlank()) addItemSubtitle(doc, item.location(), bodyFont, mutedHex);
                if (!item.contextNote().isBlank()) addItemSubtitle(doc, item.contextNote(), bodyFont, textHex);
            } else {
                addItemTitle(doc, item.jobTitle(), bodyFont, secondaryHex);
                String sub = ExportFormattingHelper.formatExperienceSubtitle(item);
                if (!sub.isBlank()) addItemSubtitle(doc, sub, bodyFont, mutedHex);
                if (!item.contextNote().isBlank()) addItemSubtitle(doc, item.contextNote(), bodyFont, mutedHex);
            }

            for (String b : item.bullets()) {
                if (!b.isBlank()) addBullet(doc, b, bodyFont, textHex, style.bodyFontSizePt());
            }
        }
    }

    private void renderProjects(
            XWPFDocument doc, List<ProjectItem> projects, TemplateStyle style, boolean isAtsModernPro,
            String bodyFont, String headFont, String accentHex, String secondaryHex, String textHex, String mutedHex) {
        if (projects == null || projects.stream().noneMatch(p -> !p.projectName().isBlank() || !p.bullets().isEmpty())) {
            return;
        }
        addSectionHeading(doc, isAtsModernPro ? "SELECTED PROJECTS" : "PROJECTS", style, headFont, accentHex, isAtsModernPro);
        for (ProjectItem p : projects) {
            if (p.projectName().isBlank() && p.bullets().isEmpty()) continue;

            if (isAtsModernPro) {
                XWPFParagraph tp = doc.createParagraph();
                tp.setSpacingBefore(45);
                tp.setSpacingAfter(20);
                XWPFRun r1 = tp.createRun();
                r1.setFontFamily(bodyFont);
                r1.setFontSize(10);
                r1.setBold(true);
                r1.setColor(secondaryHex);
                r1.setText(p.projectName());

                if (!p.toolsAndSkills().isEmpty()) {
                    XWPFRun r2 = tp.createRun();
                    r2.setFontFamily(bodyFont);
                    r2.setFontSize(9);
                    r2.setItalic(true);
                    r2.setColor(mutedHex);
                    r2.setText(" | " + String.join(", ", p.toolsAndSkills()));
                }
            } else {
                String title = p.projectName() + (!p.projectLink().isBlank() ? " (" + p.projectLink() + ")" : "");
                addItemTitle(doc, title, bodyFont, secondaryHex);
                String sub = ExportFormattingHelper.formatProjectSubtitle(p);
                if (!sub.isBlank()) addItemSubtitle(doc, sub, bodyFont, mutedHex);
            }

            if (!p.summary().isBlank() && p.bullets().isEmpty()) {
                XWPFParagraph sp = doc.createParagraph();
                sp.setSpacingAfter(40);
                XWPFRun sr = sp.createRun();
                sr.setFontFamily(bodyFont);
                sr.setFontSize(Math.round(style.bodyFontSizePt()));
                sr.setColor(textHex);
                sr.setText(p.summary());
            }
            for (String b : p.bullets()) {
                if (!b.isBlank()) addBullet(doc, b, bodyFont, textHex, style.bodyFontSizePt());
            }
        }
    }

    private void renderCertifications(
            XWPFDocument doc, List<CertificationItem> certs, TemplateStyle style,
            String headFont, String bodyFont, String accentHex, String textHex) {
        if (certs == null || certs.stream().noneMatch(c -> !c.name().isBlank())) return;
        addSectionHeading(doc, "CERTIFICATIONS", style, headFont, accentHex, "ATS_MODERN_PRO".equals(style.layoutStyle()));
        for (CertificationItem c : certs) {
            if (c.name().isBlank()) continue;
            String line = c.name()
                + (!c.issuer().isBlank() && !c.name().contains(c.issuer()) ? " - " + c.issuer() : "")
                + (!c.year().isBlank() ? " (" + c.year() + ")" : "");
            addBullet(doc, line, bodyFont, textHex, style.bodyFontSizePt());
        }
    }

    private void renderEducation(
            XWPFDocument doc, List<EducationItem> items, TemplateStyle style, boolean isAtsModernPro,
            String bodyFont, String headFont, String accentHex, String secondaryHex, String textHex, String mutedHex) {
        if (items == null || items.stream().noneMatch(e -> !e.degree().isBlank() || !e.institution().isBlank())) {
            return;
        }
        addSectionHeading(doc, "EDUCATION", style, headFont, accentHex, isAtsModernPro);
        for (EducationItem ed : items) {
            if (ed.degree().isBlank() && ed.institution().isBlank()) continue;

            if (isAtsModernPro) {
                String singleLine = ExportFormattingHelper.formatEducationSingleLine(ed);
                if (!singleLine.isBlank()) {
                    String title = ExportFormattingHelper.formatEducationTitle(ed);
                    String rest = singleLine.startsWith(title) ? singleLine.substring(title.length()) : " | " + singleLine;

                    XWPFParagraph ep = doc.createParagraph();
                    ep.setSpacingBefore(30);
                    ep.setSpacingAfter(30);
                    XWPFRun r1 = ep.createRun();
                    r1.setFontFamily(bodyFont);
                    r1.setFontSize(9);
                    r1.setBold(true);
                    r1.setColor(secondaryHex);
                    r1.setText(title);

                    if (!rest.isBlank()) {
                        XWPFRun r2 = ep.createRun();
                        r2.setFontFamily(bodyFont);
                        r2.setFontSize(9);
                        r2.setColor(textHex);
                        r2.setText(rest);
                    }
                }
            } else {
                String title = ExportFormattingHelper.formatEducationTitle(ed);
                String sub = ExportFormattingHelper.formatEducationSubtitle(ed);
                if (!title.isBlank()) addItemTitle(doc, title, bodyFont, secondaryHex);
                if (!sub.isBlank()) addItemSubtitle(doc, sub, bodyFont, mutedHex);
            }

            if (!ed.relevantCoursework().isEmpty()) {
                XWPFParagraph cp = doc.createParagraph();
                cp.setSpacingAfter(35);
                XWPFRun cr = cp.createRun();
                cr.setFontFamily(bodyFont);
                cr.setFontSize(9);
                cr.setColor(textHex);
                cr.setText("Relevant Coursework: " + String.join(", ", ed.relevantCoursework()));
            }
            for (String ach : ed.achievements()) {
                if (!ach.isBlank()) addBullet(doc, ach, bodyFont, textHex, style.bodyFontSizePt());
            }
        }
    }

    private void renderTraining(
            XWPFDocument doc, List<String> training, TemplateStyle style,
            String bodyFont, String headFont, String accentHex, String textHex) {
        if (training == null || training.isEmpty()) return;
        addSectionHeading(doc, "PROFESSIONAL TRAINING", style, headFont, accentHex, "ATS_MODERN_PRO".equals(style.layoutStyle()));
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingAfter(60);
        XWPFRun r = p.createRun();
        r.setFontFamily(bodyFont);
        r.setFontSize(9);
        r.setColor(textHex);
        r.setText(String.join(" \u2022 ", training));
    }

    private void renderFooter(XWPFDocument doc, ResumeContent content, String font, String mutedHex, String secondaryHex) {
        XWPFHeaderFooterPolicy policy = doc.getHeaderFooterPolicy();
        if (policy == null) policy = doc.createHeaderFooterPolicy();
        XWPFFooter footer = policy.createFooter(XWPFHeaderFooterPolicy.DEFAULT);
        XWPFParagraph p = footer.createParagraph();
        p.setAlignment(ParagraphAlignment.CENTER);
        XWPFRun prefixRun = p.createRun();
        prefixRun.setFontFamily(font);
        prefixRun.setFontSize(8);
        prefixRun.setColor(mutedHex);
        prefixRun.setText(ExportFormattingHelper.buildFooterPrefix(content));

        XWPFRun pageField = p.createRun();
        pageField.setFontFamily(font);
        pageField.setFontSize(8);
        pageField.setBold(true);
        pageField.setColor(secondaryHex);
        p.getCTP().addNewFldSimple().setInstr("PAGE");
    }

    private void addSectionHeading(XWPFDocument doc, String text, TemplateStyle style, String headFont, String accentHex, boolean solidAccentBorder) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingBefore(120);
        p.setSpacingAfter(50);
        if (style.dividerStyle() == DividerStyle.DOUBLE_RULE) {
            applyBottomBorder(p, accentHex, 8);
        } else if (style.dividerStyle() == DividerStyle.THIN_LINE) {
            applyBottomBorder(p, accentHex, 4);
        } else if (style.dividerStyle() == DividerStyle.ACCENT_BAR || style.dividerStyle() == DividerStyle.SOFT_TINT) {
            applyShading(p, "F1F5F9");
            applyBottomBorder(p, accentHex, 6);
        } else {
            applyBottomBorder(p, accentHex, solidAccentBorder ? 8 : 6);
        }
        XWPFRun r = p.createRun();
        r.setFontFamily(headFont);
        r.setFontSize(Math.round(style.sectionHeadingSizePt()));
        r.setBold(true);
        r.setColor(accentHex);
        r.setText(text);
    }

    private void addItemTitle(XWPFDocument doc, String text, String font, String colorHex) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingBefore(60);
        p.setSpacingAfter(20);
        XWPFRun r = p.createRun();
        r.setFontFamily(font);
        r.setFontSize(10);
        r.setBold(true);
        r.setColor(colorHex);
        r.setText(text);
    }

    private void addItemSubtitle(XWPFDocument doc, String text, String font, String mutedHex) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingBefore(0);
        p.setSpacingAfter(30);
        XWPFRun r = p.createRun();
        r.setFontFamily(font);
        r.setFontSize(9);
        r.setItalic(true);
        r.setColor(mutedHex);
        r.setText(text);
    }

    private void addBullet(XWPFDocument doc, String text, String font, String colorHex, float fontSize) {
        XWPFParagraph p = doc.createParagraph();
        p.setIndentationLeft(260);
        p.setIndentationHanging(140);
        p.setSpacingBefore(0);
        p.setSpacingAfter(28);
        XWPFRun r = p.createRun();
        r.setFontFamily(font);
        r.setFontSize(Math.round(fontSize));
        r.setColor(colorHex);
        r.setText("\u2022  " + text.strip());
    }

    private void applyBottomBorder(XWPFParagraph p, String hexColor, int sizeEighthsPt) {
        CTPPr ppr = p.getCTP().getPPr() != null ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
        CTPBdr bdr = ppr.isSetPBdr() ? ppr.getPBdr() : ppr.addNewPBdr();
        CTBorder bottom = bdr.isSetBottom() ? bdr.getBottom() : bdr.addNewBottom();
        bottom.setVal(STBorder.SINGLE);
        bottom.setSz(BigInteger.valueOf(sizeEighthsPt));
        bottom.setSpace(BigInteger.valueOf(3));
        bottom.setColor(hexColor);
    }

    private void addLeftTabStop(XWPFParagraph p, int posTwips) {
        CTPPr ppr = p.getCTP().getPPr() != null ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
        CTTabs tabs = ppr.isSetTabs() ? ppr.getTabs() : ppr.addNewTabs();
        CTTabStop tab = tabs.addNewTab();
        tab.setVal(STTabJc.LEFT);
        tab.setPos(BigInteger.valueOf(posTwips));
    }

    private void addRightTabStop(XWPFParagraph p, int posTwips) {
        CTPPr ppr = p.getCTP().getPPr() != null ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
        CTTabs tabs = ppr.isSetTabs() ? ppr.getTabs() : ppr.addNewTabs();
        CTTabStop tab = tabs.addNewTab();
        tab.setVal(STTabJc.RIGHT);
        tab.setPos(BigInteger.valueOf(posTwips));
    }

    private void stripTableBorders(XWPFTable table) {
        CTTblPr tblPr = table.getCTTbl().getTblPr();
        if (tblPr == null) tblPr = table.getCTTbl().addNewTblPr();
        CTTblBorders borders = tblPr.isSetTblBorders() ? tblPr.getTblBorders() : tblPr.addNewTblBorders();
        borders.addNewTop().setVal(STBorder.NONE);
        borders.addNewBottom().setVal(STBorder.NONE);
        borders.addNewLeft().setVal(STBorder.NONE);
        borders.addNewRight().setVal(STBorder.NONE);
        borders.addNewInsideH().setVal(STBorder.NONE);
        borders.addNewInsideV().setVal(STBorder.NONE);
    }

    private void setCellWidth(XWPFTableCell cell, int widthTwips) {
        CTTcPr tcPr = cell.getCTTc().isSetTcPr() ? cell.getCTTc().getTcPr() : cell.getCTTc().addNewTcPr();
        CTTblWidth width = tcPr.isSetTcW() ? tcPr.getTcW() : tcPr.addNewTcW();
        width.setW(BigInteger.valueOf(widthTwips));
        width.setType(STTblWidth.DXA);
    }

    private void configureMargins(XWPFDocument doc, Density density) {
        CTSectPr sectPr = doc.getDocument().getBody().addNewSectPr();
        CTPageMar margin = sectPr.addNewPgMar();
        long twips = switch (density) {
            case COMPACT -> 720L;
            case SPACIOUS -> 1080L;
            default -> 792L; // 0.55 inch crisp US Letter executive spacing
        };
        margin.setTop(BigInteger.valueOf(twips));
        margin.setBottom(BigInteger.valueOf(twips));
        margin.setLeft(BigInteger.valueOf(twips));
        margin.setRight(BigInteger.valueOf(twips));
    }

    private void applyShading(XWPFParagraph p, String fillHex) {
        CTPPr ppr = p.getCTP().getPPr() != null ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
        CTShd shd = ppr.isSetShd() ? ppr.getShd() : ppr.addNewShd();
        shd.setFill(fillHex);
    }

    private static String resolveWordFont(String fontFamily) {
        return (fontFamily != null && fontFamily.toLowerCase(Locale.ROOT).contains("times"))
            ? "Georgia"
            : "Calibri";
    }

    private static String stripHash(String hex, String fallback) {
        if (hex == null || hex.isBlank()) return fallback;
        String clean = hex.startsWith("#") ? hex.substring(1) : hex;
        return clean.length() == 6 ? clean.toUpperCase(Locale.ROOT) : fallback;
    }
}
