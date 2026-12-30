package com.opticareer.app.modules.coverletter.rendering;

import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog.CoverLetterTemplateDefinition;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTemplateCatalog.CoverLetterTemplateStyle;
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
 *
 * <p>Baseline formatting standard applied consistently across ALL 5 templates:
 * US Letter (8.5 × 11 in = 12240 × 15840 twips), 1-inch (1440 twips / 72 pt) margins on all sides,
 * native Calibri font family, 22 pt bold name, 10 pt contact details, 11 pt body text,
 * 1.15 line spacing, 8 pt (160 twips) paragraph spacing, left-aligned letter text,
 * bold recipient line followed by structured companyName & companyAddress lines,
 * and automatic subtle tightening to keep letters slightly over 350 words on 1 single page.
 */
@Component
public class DocxCoverLetterRenderer {

    private static final String WORD_FONT = "Calibri";
    private static final long LETTER_WIDTH_TWIPS = 12240L;  // 8.5 in
    private static final long LETTER_HEIGHT_TWIPS = 15840L; // 11.0 in
    private static final long ONE_INCH_TWIPS = 1440L;       // 1.0 in (72 pt)
    private static final float USABLE_HEIGHT_PT = 648f;     // 9.0 in (792 - 144)

    record DocxFitMetrics(
        double namePt,
        double contactPt,
        double bodyPt,
        double lineSpacing,
        int paraAfterTwips,
        int sectionAfterTwips,
        int headerAfterTwips,
        int sigAfterTwips
    ) {}

    private static final List<DocxFitMetrics> FIT_TIERS = List.of(
        // Tier 0: Exact client-approved baseline (250–350 words)
        new DocxFitMetrics(22.0, 10.0, 11.0, 1.15, 160, 160, 220, 140),
        // Tier 1: Slight tighten (~355–405 words)
        new DocxFitMetrics(21.0, 9.5, 10.5, 1.12, 130, 130, 180, 120),
        // Tier 2: Moderate tighten (~405–465 words)
        new DocxFitMetrics(20.0, 9.5, 10.0, 1.08, 105, 105, 150, 100),
        // Tier 3: Compact tighten (~465–535 words)
        new DocxFitMetrics(19.0, 9.0, 9.5, 1.05, 85, 85, 120, 80),
        // Tier 4: Ultra-compact 1-page fallback (~535+ words)
        new DocxFitMetrics(18.0, 9.0, 9.0, 1.02, 70, 70, 100, 70)
    );

    public byte[] render(CoverLetterContent rawContent, CoverLetterTemplateDefinition template) {
        CoverLetterContent content = rawContent != null ? rawContent.normalized() : CoverLetterContent.empty();
        CoverLetterTemplateDefinition resolved = template != null
            ? template
            : CoverLetterTemplateCatalog.resolveOrDefault(CoverLetterTemplateCatalog.DEFAULT_TEMPLATE_CODE);
        CoverLetterTemplateStyle style = resolved.style();

        String accentHex = stripHash(style.accentColor(), "0284C7");
        String secondaryHex = stripHash(style.secondaryColor(), "0F172A");
        String textHex = stripHash(style.textColor(), "1E293B");
        String mutedHex = stripHash(style.mutedColor(), "475569");
        DocxFitMetrics m = selectFitMetrics(content);

        try (XWPFDocument doc = new XWPFDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            configureDocumentDefaults(doc, m.bodyPt());
            configureUsLetterOneInchMargins(doc);

            renderHeader(doc, content, style, m, accentHex, secondaryHex, mutedHex);

            // Date (left-aligned)
            if (!content.date().isBlank()) {
                XWPFParagraph dp = createLeftParagraph(doc, 0, m.sectionAfterTwips(), m.lineSpacing());
                styleRun(dp.createRun(), m.bodyPt(), false, textHex, content.date());
            }

            // Recipient & structured Company block (left-aligned; recipient BOLD)
            List<String> companyLines = content.companyLines();
            if (!content.recipient().isBlank() || !companyLines.isEmpty()) {
                if (!content.recipient().isBlank()) {
                    XWPFParagraph rp = createLeftParagraph(doc, 0, companyLines.isEmpty() ? m.sectionAfterTwips() : 0, m.lineSpacing());
                    styleRun(rp.createRun(), m.bodyPt(), true, secondaryHex, content.recipient());
                }
                for (int i = 0; i < companyLines.size(); i++) {
                    int after = i == companyLines.size() - 1 ? m.sectionAfterTwips() : 0;
                    XWPFParagraph cp = createLeftParagraph(doc, 0, after, m.lineSpacing());
                    styleRun(cp.createRun(), m.bodyPt(), false, textHex, companyLines.get(i));
                }
            }

            // Salutation (left-aligned, bold)
            if (!content.salutation().isBlank()) {
                XWPFParagraph sp = createLeftParagraph(doc, 0, m.paraAfterTwips(), m.lineSpacing());
                styleRun(sp.createRun(), m.bodyPt(), true, secondaryHex, content.salutation());
            }

            // Body paragraphs (left-aligned, 1.15 line spacing, 8 pt after each paragraph)
            for (String para : content.bodyParagraphs()) {
                XWPFParagraph bp = createLeftParagraph(doc, 0, m.paraAfterTwips(), m.lineSpacing());
                styleRun(bp.createRun(), m.bodyPt(), false, textHex, para);
            }

            // Closing & Signature (kept together, left-aligned)
            if (!content.closing().isBlank()) {
                XWPFParagraph clp = createLeftParagraph(doc, 40, m.sigAfterTwips(), m.lineSpacing());
                clp.setKeepNext(true);
                styleRun(clp.createRun(), m.bodyPt(), false, textHex, content.closing());
            }

            String signature = !content.fullName().isBlank() ? content.fullName() : "Candidate";
            XWPFParagraph sigP = createLeftParagraph(doc, 0, 0, m.lineSpacing());
            styleRun(sigP.createRun(), m.bodyPt(), true, secondaryHex, signature);

            doc.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new DomainException(ErrorCode.INTERNAL_ERROR, "Failed generating Cover Letter DOCX: " + e.getMessage());
        }
    }

    private void renderHeader(
            XWPFDocument doc,
            CoverLetterContent content,
            CoverLetterTemplateStyle style,
            DocxFitMetrics m,
            String accentHex,
            String secondaryHex,
            String mutedHex) {
        ParagraphAlignment align = style.headerAlignment() == HeaderAlignment.CENTER
            ? ParagraphAlignment.CENTER
            : ParagraphAlignment.LEFT;
        boolean banner = "TWO_TONE_BANNER".equals(style.layoutStyle());
        boolean executive = "EXECUTIVE_SERIF".equals(style.layoutStyle());
        boolean atsClassic = "ATS_MODERN_PRO".equals(style.layoutStyle());

        if (executive) {
            XWPFParagraph topRuleP = doc.createParagraph();
            topRuleP.setAlignment(ParagraphAlignment.LEFT);
            topRuleP.setSpacingBefore(0);
            topRuleP.setSpacingAfter(80);
            topRuleP.setSpacingBetween(0.5, LineSpacingRule.AUTO);
            applyBottomBorder(topRuleP, secondaryHex, 16, 0);
        }

        String name = !content.fullName().isBlank() ? content.fullName() : "Candidate Name";
        if (atsClassic) name = name.toUpperCase(Locale.ROOT);

        XWPFParagraph nameP = doc.createParagraph();
        nameP.setAlignment(align);
        nameP.setSpacingBefore(0);
        nameP.setSpacingAfter(40);
        nameP.setSpacingBetween(1.05, LineSpacingRule.AUTO);
        if (banner) {
            applyShading(nameP, "ECFEFF");
            applyLeftBorder(nameP, accentHex, 24);
        }
        styleRun(nameP.createRun(), m.namePt(), true, secondaryHex, name);

        List<String> tokens = content.contactTokens();
        if (!tokens.isEmpty()) {
            XWPFParagraph contactP = doc.createParagraph();
            contactP.setAlignment(align);
            contactP.setSpacingBefore(0);
            contactP.setSpacingAfter(m.headerAfterTwips());
            contactP.setSpacingBetween(m.lineSpacing(), LineSpacingRule.AUTO);
            if (banner) {
                applyShading(contactP, "ECFEFF");
                applyLeftBorder(contactP, accentHex, 24);
                applyBottomBorder(contactP, accentHex, 20, 6);
            } else if (executive) {
                applyDoubleBottomBorder(contactP, accentHex, secondaryHex);
            } else if (style.dividerStyle() == DividerStyle.THIN_LINE) {
                applyBottomBorder(contactP, accentHex, 6, 4);
            } else {
                applyBottomBorder(contactP, accentHex, 10, 4);
            }
            styleRun(contactP.createRun(), m.contactPt(), false, mutedHex, String.join(" | ", tokens));
        } else {
            if (banner) {
                applyBottomBorder(nameP, accentHex, 20, 6);
            } else if (executive) {
                applyDoubleBottomBorder(nameP, accentHex, secondaryHex);
            } else {
                applyBottomBorder(nameP, accentHex, style.dividerStyle() == DividerStyle.THIN_LINE ? 6 : 10, 4);
            }
            nameP.setSpacingAfter(m.headerAfterTwips());
        }
    }

    private DocxFitMetrics selectFitMetrics(CoverLetterContent content) {
        for (DocxFitMetrics tier : FIT_TIERS) {
            if (estimateHeightPt(content, tier) <= USABLE_HEIGHT_PT) {
                return tier;
            }
        }
        return FIT_TIERS.get(FIT_TIERS.size() - 1);
    }

    /**
     * Conservative height estimator aligned with Word/LibreOffice Calibri line metrics
     * (Calibri single-line intrinsic height ≈ 1.22 × font size).
     */
    private static double estimateHeightPt(CoverLetterContent c, DocxFitMetrics m) {
        double used = 0.0;
        double lineFactor = 1.22 * m.lineSpacing();
        double charsPerLine = Math.max(55.0, 96.0 * (11.0 / m.bodyPt()));

        // Header (name + contact + divider + gap)
        used += (m.namePt() * 1.22) + (c.contactTokens().isEmpty() ? 0 : (m.contactPt() * lineFactor))
            + 8.0 + (m.headerAfterTwips() / 20.0);

        double bodyLinePt = m.bodyPt() * lineFactor;
        double paraGapPt = m.paraAfterTwips() / 20.0;
        double sectionGapPt = m.sectionAfterTwips() / 20.0;

        if (!c.date().isBlank()) used += bodyLinePt + sectionGapPt;
        if (!c.recipient().isBlank()) used += bodyLinePt;
        used += c.companyLines().size() * bodyLinePt;
        if (!c.recipient().isBlank() || !c.companyLines().isEmpty()) used += sectionGapPt;
        if (!c.salutation().isBlank()) used += bodyLinePt + paraGapPt;

        for (String p : c.bodyParagraphs()) {
            int estLines = Math.max(1, (int) Math.ceil(p.length() / charsPerLine));
            used += (estLines * bodyLinePt) + paraGapPt;
        }

        used += 2.0 + (c.closing().isBlank() ? 0 : bodyLinePt + (m.sigAfterTwips() / 20.0)) + bodyLinePt;
        return used;
    }

    private XWPFParagraph createLeftParagraph(XWPFDocument doc, int spaceBeforeTwips, int spaceAfterTwips, double lineSpacing) {
        XWPFParagraph p = doc.createParagraph();
        p.setAlignment(ParagraphAlignment.LEFT);
        p.setSpacingBefore(spaceBeforeTwips);
        p.setSpacingAfter(spaceAfterTwips);
        p.setSpacingBetween(lineSpacing, LineSpacingRule.AUTO);
        return p;
    }

    private static void styleRun(XWPFRun run, double sizePt, boolean bold, String hexColor, String text) {
        run.setFontFamily(WORD_FONT);
        setAllScriptFonts(run, WORD_FONT);
        run.setFontSize(sizePt);
        run.setBold(bold);
        run.setColor(hexColor);
        run.setText(text);
    }

    private static void setAllScriptFonts(XWPFRun run, String fontName) {
        CTRPr rpr = run.getCTR().isSetRPr() ? run.getCTR().getRPr() : run.getCTR().addNewRPr();
        CTFonts fonts = rpr.sizeOfRFontsArray() > 0 ? rpr.getRFontsArray(0) : rpr.addNewRFonts();
        fonts.setAscii(fontName);
        fonts.setHAnsi(fontName);
        fonts.setCs(fontName);
        fonts.setEastAsia(fontName);
    }

    private void configureDocumentDefaults(XWPFDocument doc, double bodyPt) {
        XWPFStyles styles = doc.createStyles();
        CTStyles ctStyles = CTStyles.Factory.newInstance();
        CTDocDefaults defaults = ctStyles.isSetDocDefaults() ? ctStyles.getDocDefaults() : ctStyles.addNewDocDefaults();
        CTRPrDefault rprDefault = defaults.isSetRPrDefault() ? defaults.getRPrDefault() : defaults.addNewRPrDefault();
        CTRPr rpr = rprDefault.isSetRPr() ? rprDefault.getRPr() : rprDefault.addNewRPr();
        CTFonts fonts = rpr.sizeOfRFontsArray() > 0 ? rpr.getRFontsArray(0) : rpr.addNewRFonts();
        fonts.setAscii(WORD_FONT);
        fonts.setHAnsi(WORD_FONT);
        fonts.setCs(WORD_FONT);
        fonts.setEastAsia(WORD_FONT);

        CTHpsMeasure sz = rpr.sizeOfSzArray() > 0 ? rpr.getSzArray(0) : rpr.addNewSz();
        sz.setVal(BigInteger.valueOf(Math.round(bodyPt * 2.0)));
        CTHpsMeasure szCs = rpr.sizeOfSzCsArray() > 0 ? rpr.getSzCsArray(0) : rpr.addNewSzCs();
        szCs.setVal(BigInteger.valueOf(Math.round(bodyPt * 2.0)));
        styles.setStyles(ctStyles);
    }

    private void configureUsLetterOneInchMargins(XWPFDocument doc) {
        CTSectPr sectPr = doc.getDocument().getBody().isSetSectPr()
            ? doc.getDocument().getBody().getSectPr()
            : doc.getDocument().getBody().addNewSectPr();

        CTPageSz pgSz = sectPr.isSetPgSz() ? sectPr.getPgSz() : sectPr.addNewPgSz();
        pgSz.setW(BigInteger.valueOf(LETTER_WIDTH_TWIPS));
        pgSz.setH(BigInteger.valueOf(LETTER_HEIGHT_TWIPS));

        CTPageMar margin = sectPr.isSetPgMar() ? sectPr.getPgMar() : sectPr.addNewPgMar();
        BigInteger oneInch = BigInteger.valueOf(ONE_INCH_TWIPS);
        margin.setTop(oneInch);
        margin.setBottom(oneInch);
        margin.setLeft(oneInch);
        margin.setRight(oneInch);
        margin.setHeader(BigInteger.valueOf(720L));
        margin.setFooter(BigInteger.valueOf(720L));
    }

    private void applyBottomBorder(XWPFParagraph p, String hexColor, int sizeEighthsPt, int spacePt) {
        CTPPr ppr = p.getCTP().getPPr() != null ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
        CTPBdr bdr = ppr.isSetPBdr() ? ppr.getPBdr() : ppr.addNewPBdr();
        CTBorder bottom = bdr.isSetBottom() ? bdr.getBottom() : bdr.addNewBottom();
        bottom.setVal(STBorder.SINGLE);
        bottom.setSz(BigInteger.valueOf(sizeEighthsPt));
        bottom.setSpace(BigInteger.valueOf(spacePt));
        bottom.setColor(hexColor);
    }

    private void applyDoubleBottomBorder(XWPFParagraph p, String colorHex, String accentHex) {
        CTPPr ppr = p.getCTP().getPPr() != null ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
        CTPBdr bdr = ppr.isSetPBdr() ? ppr.getPBdr() : ppr.addNewPBdr();
        CTBorder bottom = bdr.isSetBottom() ? bdr.getBottom() : bdr.addNewBottom();
        bottom.setVal(STBorder.DOUBLE);
        bottom.setSz(BigInteger.valueOf(10));
        bottom.setSpace(BigInteger.valueOf(4));
        bottom.setColor(accentHex != null && !accentHex.isBlank() ? accentHex : colorHex);
    }

    private void applyLeftBorder(XWPFParagraph p, String hexColor, int sizeEighthsPt) {
        CTPPr ppr = p.getCTP().getPPr() != null ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
        CTPBdr bdr = ppr.isSetPBdr() ? ppr.getPBdr() : ppr.addNewPBdr();
        CTBorder left = bdr.isSetLeft() ? bdr.getLeft() : bdr.addNewLeft();
        left.setVal(STBorder.SINGLE);
        left.setSz(BigInteger.valueOf(sizeEighthsPt));
        left.setSpace(BigInteger.valueOf(8));
        left.setColor(hexColor);
    }

    private void applyShading(XWPFParagraph p, String fillHex) {
        CTPPr ppr = p.getCTP().getPPr() != null ? p.getCTP().getPPr() : p.getCTP().addNewPPr();
        CTShd shd = ppr.isSetShd() ? ppr.getShd() : ppr.addNewShd();
        shd.setFill(fillHex);
    }

    private static String stripHash(String hex, String fallback) {
        if (hex == null || hex.isBlank()) return fallback;
        String clean = hex.startsWith("#") ? hex.substring(1) : hex;
        return clean.length() == 6 ? clean.toUpperCase(Locale.ROOT) : fallback;
    }
}
