package com.opticareer.app.modules.resume.rendering;

import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.modules.resume.domain.ResumeContent.*;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.Density;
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
import org.apache.poi.xwpf.usermodel.*;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTPageMar;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTSectPr;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTShd;
import org.springframework.stereotype.Component;

/**
 * Editable Microsoft Word (.docx) resume generator using Apache POI XWPFDocument (OOXML).
 * Mirrors all 6 templates (typography, accent hex colors, header alignment, section order, borders)
 * cleanly without multi-column ATS parsing traps.
 */
@Component
public class DocxResumeRenderer {

    public byte[] render(ResumeContent rawContent, TemplateDefinition template) {
        ResumeContent content = rawContent != null ? rawContent.normalized() : ResumeContent.empty();
        TemplateDefinition resolved = template != null
            ? template
            : ResumeTemplateCatalog.resolveOrDefault(ResumeTemplateCatalog.DEFAULT_TEMPLATE_CODE);
        TemplateStyle style = resolved.style();

        String bodyFont = resolveWordFont(style.fontFamily());
        String headFont = resolveWordFont(style.headingFontFamily());
        String accentHex = stripHash(style.accentColor(), "0284C7");
        String secondaryHex = stripHash(style.secondaryColor(), "0F172A");
        String textHex = stripHash(style.textColor(), "111827");
        String mutedHex = stripHash(style.mutedColor(), "4B5563");

        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            configureMargins(doc, style.density());

            renderHeader(doc, content.contact(), style, bodyFont, headFont, accentHex, secondaryHex, mutedHex);

            for (String section : style.defaultSectionOrder()) {
                switch (section) {
                    case "SUMMARY" -> renderSummary(doc, content.summary(), style, bodyFont, headFont, accentHex, textHex);
                    case "EXPERIENCE" -> renderExperience(doc, content.experience(), style, bodyFont, headFont, accentHex, secondaryHex, textHex, mutedHex);
                    case "PROJECTS" -> renderProjects(doc, content.projects(), style, bodyFont, headFont, accentHex, secondaryHex, textHex, mutedHex);
                    case "SKILLS" -> renderSkills(doc, content.skills(), style, bodyFont, headFont, accentHex, textHex, mutedHex);
                    case "EDUCATION" -> renderEducation(doc, content.education(), style, bodyFont, headFont, accentHex, secondaryHex, textHex, mutedHex);
                    case "CERTIFICATIONS" -> renderCertifications(doc, content.certifications(), style, bodyFont, headFont, accentHex, textHex);
                    default -> {}
                }
            }

            doc.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException(ErrorCode.INTERNAL_ERROR, "Failed generating DOCX resume: " + e.getMessage());
        }
    }

    private void renderHeader(
            XWPFDocument doc, Contact contact, TemplateStyle style,
            String bodyFont, String headFont, String accentHex, String secondaryHex, String mutedHex) {
        ParagraphAlignment align = style.headerAlignment() == HeaderAlignment.CENTER
            ? ParagraphAlignment.CENTER
            : ParagraphAlignment.LEFT;
        boolean banner = "TWO_TONE_BANNER".equals(style.layoutStyle());

        XWPFParagraph nameP = doc.createParagraph();
        nameP.setAlignment(align);
        nameP.setSpacingBefore(0);
        nameP.setSpacingAfter(40);
        if (banner) {
            applyShading(nameP, "ECFEFF");
        }
        XWPFRun nameRun = nameP.createRun();
        nameRun.setFontFamily(headFont);
        nameRun.setFontSize(Math.round(style.nameFontSizePt()));
        nameRun.setBold(true);
        nameRun.setColor(secondaryHex);
        nameRun.setText(!contact.fullName().isBlank() ? contact.fullName() : "Candidate Name");

        if (!contact.targetRoleTitle().isBlank()) {
            XWPFParagraph roleP = doc.createParagraph();
            roleP.setAlignment(align);
            roleP.setSpacingBefore(0);
            roleP.setSpacingAfter(40);
            if (banner) applyShading(roleP, "ECFEFF");
            XWPFRun roleRun = roleP.createRun();
            roleRun.setFontFamily(headFont);
            roleRun.setFontSize(11);
            roleRun.setBold(true);
            roleRun.setColor(accentHex);
            roleRun.setText(contact.targetRoleTitle());
        }

        List<String> tokens = ExportFormattingHelper.contactLineTokens(contact);
        if (!tokens.isEmpty()) {
            XWPFParagraph contactP = doc.createParagraph();
            contactP.setAlignment(align);
            contactP.setSpacingBefore(0);
            contactP.setSpacingAfter(120);
            contactP.setBorderBottom(Borders.SINGLE);
            if (banner) applyShading(contactP, "ECFEFF");
            XWPFRun contactRun = contactP.createRun();
            contactRun.setFontFamily(bodyFont);
            contactRun.setFontSize(9);
            contactRun.setColor(mutedHex);
            contactRun.setText(String.join("  |  ", tokens));
        }
    }

    private void renderSummary(
            XWPFDocument doc, String summary, TemplateStyle style,
            String bodyFont, String headFont, String accentHex, String textHex) {
        if (summary == null || summary.isBlank()) return;
        addSectionHeading(doc, "PROFESSIONAL SUMMARY", style, headFont, accentHex);
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingAfter(100);
        XWPFRun r = p.createRun();
        r.setFontFamily(bodyFont);
        r.setFontSize(Math.round(style.bodyFontSizePt()));
        r.setColor(textHex);
        r.setText(summary);
    }

    private void renderExperience(
            XWPFDocument doc, List<ExperienceItem> items, TemplateStyle style,
            String bodyFont, String headFont, String accentHex, String secondaryHex, String textHex, String mutedHex) {
        if (items == null || items.stream().noneMatch(e -> !e.jobTitle().isBlank() || !e.company().isBlank() || !e.bullets().isEmpty())) {
            return;
        }
        addSectionHeading(doc, "EXPERIENCE", style, headFont, accentHex);
        for (ExperienceItem item : items) {
            if (item.jobTitle().isBlank() && item.company().isBlank() && item.bullets().isEmpty()) continue;
            addItemTitle(doc, item.jobTitle(), bodyFont, secondaryHex);
            String sub = ExportFormattingHelper.formatExperienceSubtitle(item);
            if (!sub.isBlank()) addItemSubtitle(doc, sub, bodyFont, mutedHex);
            for (String b : item.bullets()) {
                if (!b.isBlank()) addBullet(doc, b, bodyFont, textHex, style.bodyFontSizePt());
            }
        }
    }

    private void renderProjects(
            XWPFDocument doc, List<ProjectItem> projects, TemplateStyle style,
            String bodyFont, String headFont, String accentHex, String secondaryHex, String textHex, String mutedHex) {
        if (projects == null || projects.stream().noneMatch(p -> !p.projectName().isBlank() || !p.bullets().isEmpty())) {
            return;
        }
        addSectionHeading(doc, "PROJECTS", style, headFont, accentHex);
        for (ProjectItem p : projects) {
            if (p.projectName().isBlank() && p.bullets().isEmpty()) continue;
            String title = p.projectName() + (!p.projectLink().isBlank() ? " (" + p.projectLink() + ")" : "");
            addItemTitle(doc, title, bodyFont, secondaryHex);
            String sub = ExportFormattingHelper.formatProjectSubtitle(p);
            if (!sub.isBlank()) addItemSubtitle(doc, sub, bodyFont, mutedHex);
            if (!p.summary().isBlank()) {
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

    private void renderSkills(
            XWPFDocument doc, SkillsSection skills, TemplateStyle style,
            String bodyFont, String headFont, String accentHex, String textHex, String mutedHex) {
        if (skills == null) return;
        String skillsLine = ExportFormattingHelper.formatSkillsLine(skills);
        String langsLine = ExportFormattingHelper.formatLanguagesLine(skills);
        if (skillsLine.isBlank() && langsLine.isBlank()) return;

        addSectionHeading(doc, "SKILLS", style, headFont, accentHex);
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

    private void renderEducation(
            XWPFDocument doc, List<EducationItem> items, TemplateStyle style,
            String bodyFont, String headFont, String accentHex, String secondaryHex, String textHex, String mutedHex) {
        if (items == null || items.stream().noneMatch(e -> !e.degree().isBlank() || !e.institution().isBlank())) {
            return;
        }
        addSectionHeading(doc, "EDUCATION", style, headFont, accentHex);
        for (EducationItem ed : items) {
            if (ed.degree().isBlank() && ed.institution().isBlank()) continue;
            String title = ed.degree() + (!ed.fieldOfStudy().isBlank() ? " in " + ed.fieldOfStudy() : "");
            if (!title.isBlank()) addItemTitle(doc, title, bodyFont, secondaryHex);
            String sub = ExportFormattingHelper.formatEducationSubtitle(ed);
            if (!sub.isBlank()) addItemSubtitle(doc, sub, bodyFont, mutedHex);
            if (!ed.relevantCoursework().isEmpty()) {
                XWPFParagraph cp = doc.createParagraph();
                cp.setSpacingAfter(40);
                XWPFRun cr = cp.createRun();
                cr.setFontFamily(bodyFont);
                cr.setFontSize(Math.round(style.bodyFontSizePt()));
                cr.setColor(textHex);
                cr.setText("Relevant Coursework: " + String.join(", ", ed.relevantCoursework()));
            }
            for (String ach : ed.achievements()) {
                if (!ach.isBlank()) addBullet(doc, ach, bodyFont, textHex, style.bodyFontSizePt());
            }
        }
    }

    private void renderCertifications(
            XWPFDocument doc, List<CertificationItem> certs, TemplateStyle style,
            String bodyFont, String headFont, String accentHex, String textHex) {
        if (certs == null || certs.stream().noneMatch(c -> !c.name().isBlank())) return;
        addSectionHeading(doc, "CERTIFICATIONS", style, headFont, accentHex);
        for (CertificationItem c : certs) {
            if (c.name().isBlank()) continue;
            String line = c.name()
                + (!c.issuer().isBlank() ? " - " + c.issuer() : "")
                + (!c.year().isBlank() ? " (" + c.year() + ")" : "");
            addBullet(doc, line, bodyFont, textHex, style.bodyFontSizePt());
        }
    }

    private void addSectionHeading(XWPFDocument doc, String text, TemplateStyle style, String headFont, String accentHex) {
        XWPFParagraph p = doc.createParagraph();
        p.setSpacingBefore(140);
        p.setSpacingAfter(60);
        p.setBorderBottom(Borders.SINGLE);
        if ("ACCENT_BAR".equals(style.dividerStyle().name()) || "SOFT_TINT".equals(style.dividerStyle().name())) {
            applyShading(p, "F1F5F9");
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
        p.setSpacingAfter(40);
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
        p.setSpacingAfter(35);
        XWPFRun r = p.createRun();
        r.setFontFamily(font);
        r.setFontSize(Math.round(fontSize));
        r.setColor(colorHex);
        r.setText("•  " + text.strip());
    }

    private void configureMargins(XWPFDocument doc, Density density) {
        CTSectPr sectPr = doc.getDocument().getBody().addNewSectPr();
        CTPageMar margin = sectPr.addNewPgMar();
        long twips = switch (density) {
            case COMPACT -> 720L;   // 0.5 inch
            case SPACIOUS -> 1080L; // 0.75 inch
            default -> 900L;        // 0.625 inch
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
