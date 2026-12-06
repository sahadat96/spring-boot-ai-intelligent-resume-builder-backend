package com.opticareer.app.modules.coverletter.rendering;

import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog.CoverLetterTemplateDefinition;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog.CoverLetterTemplateStyle;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.Density;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.DividerStyle;
import com.opticareer.app.modules.resume.domain.ResumeTemplateCatalog.HeaderAlignment;
import com.opticareer.app.shared.error.DomainException;
import com.opticareer.app.shared.error.ErrorCode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigInteger;
import java.util.List;
import java.util.Locale;
import org.apache.poi.xwpf.usermodel.*;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.*;
import org.springframework.stereotype.Component;

/**
 * Editable Microsoft Word (.docx) Cover Letter renderer using Apache POI XWPFDocument.
 * Matches every template visually 1-to-1 with {@link PdfCoverLetterRenderer}.
 */
@Component
public class DocxCoverLetterRenderer {

    public byte[] render(CoverLetterContent rawContent, CoverLetterTemplateDefinition template) {
        CoverLetterContent content = rawContent != null ? rawContent.normalized() : CoverLetterContent.empty();
        CoverLetterTemplateDefinition resolved = template != null
            ? template
            : CoverLetterTemplateCatalog.resolveOrDefault(CoverLetterTemplateCatalog.DEFAULT_TEMPLATE_CODE);
        CoverLetterTemplateStyle style = resolved.style();

        String bodyFont = resolveWordFont(style.fontFamily());
        String headFont = resolveWordFont(style.headingFontFamily());
        String accentHex = stripHash(style.accentColor(), "0284C7");
        String secondaryHex = stripHash(style.secondaryColor(), "0F172A");
        String textHex = stripHash(style.textColor(), "1E293B");
        String mutedHex = stripHash(style.mutedColor(), "475569");

        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            configureMargins(doc, style.density());
            renderHeader(doc, content, style, bodyFont, headFont, accentHex, secondaryHex, mutedHex);

            // Date
            if (!content.date().isBlank()) {
                XWPFParagraph dp = doc.createParagraph();
                dp.setSpacingBefore(120);
                dp.setSpacingAfter(180);
                XWPFRun dr = dp.createRun();
                dr.setFontFamily(bodyFont);
                dr.setFontSize(Math.round(style.bodyFontSizePt()));
                dr.setColor(textHex);
                dr.setText(content.date());
            }

            // Recipient & Company Block
            List<String> companyLines = content.companyLines();
            if (!content.recipient().isBlank() || !companyLines.isEmpty()) {
                if (!content.recipient().isBlank()) {
                    XWPFParagraph rp = doc.createParagraph();
                    rp.setSpacingBefore(0);
                    rp.setSpacingAfter(20);
                    XWPFRun rr = rp.createRun();
                    rr.setFontFamily(bodyFont);
                    rr.setFontSize(Math.round(style.bodyFontSizePt()));
                    rr.setBold(true);
                    rr.setColor(secondaryHex);
                    rr.setText(content.recipient());
                }
                for (int i = 0; i < companyLines.size(); i++) {
                    XWPFParagraph cp = doc.createParagraph();
                    cp.setSpacingBefore(0);
                    cp.setSpacingAfter(i == companyLines.size() - 1 ? 200 : 20);
                    XWPFRun cr = cp.createRun();
                    cr.setFontFamily(bodyFont);
                    cr.setFontSize(Math.round(style.bodyFontSizePt()));
                    cr.setColor(textHex);
                    cr.setText(companyLines.get(i));
                }
                if (companyLines.isEmpty()) {
                    // Ensure spacing after recipient when no company lines exist
                    doc.getLastParagraph().setSpacingAfter(200);
                }
            }

            // Salutation
            if (!content.salutation().isBlank()) {
                XWPFParagraph sp = doc.createParagraph();
                sp.setSpacingBefore(0);
                sp.setSpacingAfter(160);
                XWPFRun sr = sp.createRun();
                sr.setFontFamily(bodyFont);
                sr.setFontSize(Math.round(style.bodyFontSizePt()));
                sr.setBold(true);
                sr.setColor(secondaryHex);
                sr.setText(content.salutation());
            }

            // Body paragraphs
            for (String para : content.bodyParagraphs()) {
                XWPFParagraph bp = doc.createParagraph();
                bp.setSpacingBefore(0);
                bp.setSpacingAfter(160);
                bp.setSpacingBetween(1.15);
                XWPFRun br = bp.createRun();
                br.setFontFamily(bodyFont);
                br.setFontSize(Math.round(style.bodyFontSizePt()));
                br.setColor(textHex);
                br.setText(para);
            }

            // Closing & Signature
            if (!content.closing().isBlank()) {
                XWPFParagraph clp = doc.createParagraph();
                clp.setSpacingBefore(100);
                clp.setSpacingAfter(60);
                XWPFRun clr = clp.createRun();
                clr.setFontFamily(bodyFont);
                clr.setFontSize(Math.round(style.bodyFontSizePt()));
                clr.setColor(textHex);
                clr.setText(content.closing());
            }

            String signature = !content.fullName().isBlank() ? content.fullName() : "Candidate";
            XWPFParagraph sigP = doc.createParagraph();
            sigP.setSpacingBefore(0);
            sigP.setSpacingAfter(0);
            XWPFRun sigR = sigP.createRun();
            sigR.setFontFamily(bodyFont);
            sigR.setFontSize(Math.round(style.bodyFontSizePt()));
            sigR.setBold(true);
            sigR.setColor(secondaryHex);
            sigR.setText(signature);

            doc.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException(ErrorCode.INTERNAL_ERROR, "Failed generating Cover Letter DOCX: " + e.getMessage());
        }
    }

    private void renderHeader(
            XWPFDocument doc, CoverLetterContent content, CoverLetterTemplateStyle style,
            String bodyFont, String headFont, String accentHex, String secondaryHex, String mutedHex) {
        ParagraphAlignment align = style.headerAlignment() == HeaderAlignment.CENTER
            ? ParagraphAlignment.CENTER
            : ParagraphAlignment.LEFT;
        boolean banner = "TWO_TONE_BANNER".equals(style.layoutStyle());
        boolean executive = "EXECUTIVE_SERIF".equals(style.layoutStyle());
        boolean atsClassic = "ATS_MODERN_PRO".equals(style.layoutStyle());

        if (executive) {
            XWPFParagraph topRuleP = doc.createParagraph();
            topRuleP.setSpacingBefore(0);
            topRuleP.setSpacingAfter(60);
            applyBottomBorder(topRuleP, secondaryHex, 16);
        }

        String name = !content.fullName().isBlank() ? content.fullName() : "Candidate Name";
        if (atsClassic) name = name.toUpperCase(Locale.ROOT);

        XWPFParagraph nameP = doc.createParagraph();
        nameP.setAlignment(align);
        nameP.setSpacingBefore(0);
        nameP.setSpacingAfter(30);
        if (banner) {
            applyShading(nameP, "ECFEFF");
            applyLeftBorder(nameP, accentHex, 24);
        }
        XWPFRun nameRun = nameP.createRun();
        nameRun.setFontFamily(headFont);
        nameRun.setFontSize(Math.round(style.nameFontSizePt()));
        nameRun.setBold(true);
        nameRun.setColor(secondaryHex);
        nameRun.setText(name);

        List<String> tokens = content.contactTokens();
        if (!tokens.isEmpty()) {
            XWPFParagraph contactP = doc.createParagraph();
            contactP.setAlignment(align);
            contactP.setSpacingBefore(0);
            contactP.setSpacingAfter(120);
            if (banner) {
                applyShading(contactP, "ECFEFF");
                applyLeftBorder(contactP, accentHex, 24);
                applyBottomBorder(contactP, accentHex, 24);
            } else if (executive) {
                applyDoubleBottomBorder(contactP, accentHex);
            } else if (style.dividerStyle() == DividerStyle.THIN_LINE) {
                applyBottomBorder(contactP, accentHex, 4);
            } else {
                applyBottomBorder(contactP, accentHex, 8);
            }
            XWPFRun contactRun = contactP.createRun();
            contactRun.setFontFamily(bodyFont);
            contactRun.setFontSize(9);
            contactRun.setColor(mutedHex);
            contactRun.setText(String.join(" | ", tokens));
        } else {
            // Apply divider under name if contact tokens are empty
            if (banner) {
                applyBottomBorder(nameP, accentHex, 24);
            } else if (executive) {
                applyDoubleBottomBorder(nameP, accentHex);
            } else {
                applyBottomBorder(nameP, accentHex, style.dividerStyle() == DividerStyle.THIN_LINE ? 4 : 8);
            }
            nameP.setSpacingAfter(120);
        }
    }

    private void applyBottomBorder(XWPFParagraph p, String hexColor, int sizeEighthsPt) {
        CTPPr ppr = p.getCTP().getPPr() != null ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
        CTPBdr bdr = ppr.isSetPBdr() ? ppr.getPBdr() : ppr.addNewPBdr();
        CTBorder bottom = bdr.isSetBottom() ? bdr.getBottom() : bdr.addNewBottom();
        bottom.setVal(STBorder.SINGLE);
        bottom.setSz(BigInteger.valueOf(sizeEighthsPt));
        bottom.setSpace(BigInteger.valueOf(4));
        bottom.setColor(hexColor);
    }

    private void applyDoubleBottomBorder(XWPFParagraph p, String colorHex) {
        CTPPr ppr = p.getCTP().getPPr() != null ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
        CTPBdr bdr = ppr.isSetPBdr() ? ppr.getPBdr() : ppr.addNewPBdr();
        CTBorder bottom = bdr.isSetBottom() ? bdr.getBottom() : bdr.addNewBottom();
        bottom.setVal(STBorder.DOUBLE);
        bottom.setSz(BigInteger.valueOf(12));
        bottom.setSpace(BigInteger.valueOf(4));
        bottom.setColor(colorHex);
    }

    private void applyLeftBorder(XWPFParagraph p, String hexColor, int sizeEighthsPt) {
        CTPPr ppr = p.getCTP().getPPr() != null ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
        CTPBdr bdr = ppr.isSetPBdr() ? ppr.getPBdr() : ppr.addNewPBdr();
        CTBorder left = bdr.isSetLeft() ? bdr.getLeft() : bdr.addNewLeft();
        left.setVal(STBorder.SINGLE);
        left.setSz(BigInteger.valueOf(sizeEighthsPt));
        left.setSpace(BigInteger.valueOf(6));
        left.setColor(hexColor);
    }

    private void applyShading(XWPFParagraph p, String fillHex) {
        CTPPr ppr = p.getCTP().getPPr() != null ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
        CTShd shd = ppr.isSetShd() ? ppr.getShd() : ppr.addNewShd();
        shd.setFill(fillHex);
    }

    private void configureMargins(XWPFDocument doc, Density density) {
        CTSectPr sectPr = doc.getDocument().getBody().addNewSectPr();
        CTPageMar margin = sectPr.addNewPgMar();
        long twips = density == Density.SPACIOUS ? 1120L : 1000L; // ~0.7 inch classic business letter margin
        margin.setTop(BigInteger.valueOf(twips));
        margin.setBottom(BigInteger.valueOf(twips));
        margin.setLeft(BigInteger.valueOf(twips));
        margin.setRight(BigInteger.valueOf(twips));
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
