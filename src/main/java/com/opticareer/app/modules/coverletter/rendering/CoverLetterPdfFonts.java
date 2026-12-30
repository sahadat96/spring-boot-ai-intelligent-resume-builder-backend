package com.opticareer.app.modules.coverletter.rendering;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Resolves and embeds Calibri (when installed/supplied) or the metric-compatible Carlito clone,
 * falling back cleanly to the bundled SIL-OFL Liberation Sans font, then Helvetica.
 * Caching the raw font bytes avoids repeated classpath/disk reads across PDF exports while
 * loading a fresh {@link PDType0Font} per {@link PDDocument} as required by PDFBox.
 */
final class CoverLetterPdfFonts {

    private static final Logger log = LoggerFactory.getLogger(CoverLetterPdfFonts.class);

    private static final List<String> REGULAR_CLASSPATH_CANDIDATES = List.of(
        "fonts/Calibri.ttf",
        "fonts/calibri.ttf",
        "fonts/Carlito-Regular.ttf",
        "fonts/LiberationSans-Regular.ttf"
    );
    private static final List<String> BOLD_CLASSPATH_CANDIDATES = List.of(
        "fonts/Calibri-Bold.ttf",
        "fonts/calibrib.ttf",
        "fonts/Carlito-Bold.ttf",
        "fonts/LiberationSans-Bold.ttf"
    );

    private static final List<String> REGULAR_SYSTEM_PATHS = List.of(
        "C:/Windows/Fonts/calibri.ttf",
        "/Library/Fonts/Calibri.ttf",
        "/System/Library/Fonts/Supplemental/Calibri.ttf",
        "/usr/share/fonts/truetype/crosextra/Carlito-Regular.ttf",
        "/usr/share/fonts/truetype/carlito/Carlito-Regular.ttf",
        "/usr/share/fonts/carlito/Carlito-Regular.ttf",
        "/usr/share/fonts/microsoft/calibri.ttf",
        "/usr/share/fonts/truetype/msttcorefonts/calibri.ttf"
    );
    private static final List<String> BOLD_SYSTEM_PATHS = List.of(
        "C:/Windows/Fonts/calibrib.ttf",
        "/Library/Fonts/Calibri Bold.ttf",
        "/System/Library/Fonts/Supplemental/Calibri Bold.ttf",
        "/usr/share/fonts/truetype/crosextra/Carlito-Bold.ttf",
        "/usr/share/fonts/truetype/carlito/Carlito-Bold.ttf",
        "/usr/share/fonts/carlito/Carlito-Bold.ttf",
        "/usr/share/fonts/microsoft/calibrib.ttf",
        "/usr/share/fonts/truetype/msttcorefonts/calibrib.ttf"
    );

    private static final FontBytes REGULAR_BYTES = resolveFontBytes(REGULAR_SYSTEM_PATHS, REGULAR_CLASSPATH_CANDIDATES);
    private static final FontBytes BOLD_BYTES = resolveFontBytes(BOLD_SYSTEM_PATHS, BOLD_CLASSPATH_CANDIDATES);

    private CoverLetterPdfFonts() {}

    record LoadedFonts(PDFont regular, PDFont bold, String familyLabel) {}

    static LoadedFonts load(PDDocument doc) {
        PDFont regular = instantiate(doc, REGULAR_BYTES, Standard14Fonts.FontName.HELVETICA);
        PDFont bold = instantiate(doc, BOLD_BYTES, Standard14Fonts.FontName.HELVETICA_BOLD);
        String label = REGULAR_BYTES != null ? REGULAR_BYTES.label() : "Helvetica";
        return new LoadedFonts(regular, bold, label);
    }

    private static PDFont instantiate(PDDocument doc, FontBytes fontBytes, Standard14Fonts.FontName fallback) {
        if (fontBytes != null) {
            try {
                return PDType0Font.load(doc, new ByteArrayInputStream(fontBytes.bytes()), true);
            } catch (Exception e) {
                log.warn("Failed embedding font {} into Cover Letter PDF, falling back to {}: {}",
                    fontBytes.label(), fallback, e.getMessage());
            }
        }
        return new PDType1Font(fallback);
    }

    private static FontBytes resolveFontBytes(List<String> systemPaths, List<String> classpathCandidates) {
        // 1. Prefer real Calibri or metric-compatible Carlito from system font directories
        for (String pathStr : systemPaths) {
            try {
                Path path = Path.of(pathStr);
                if (Files.isRegularFile(path) && Files.isReadable(path)) {
                    return new FontBytes(path.getFileName().toString(), Files.readAllBytes(path));
                }
            } catch (IOException ignored) {
            }
        }

        // 2. Prefer Calibri / Carlito / bundled Liberation Sans from classpath resources
        ClassLoader cl = CoverLetterPdfFonts.class.getClassLoader();
        for (String resource : classpathCandidates) {
            try (InputStream is = cl.getResourceAsStream(resource)) {
                if (is != null) {
                    return new FontBytes(resource, is.readAllBytes());
                }
            } catch (IOException ignored) {
            }
        }

        return null;
    }

    private record FontBytes(String label, byte[] bytes) {}
}
