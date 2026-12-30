package com.opticareer.app.modules.coverletter.domain;

import com.opticareer.app.modules.analysis.domain.ParsedDocument;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Deterministic parser that converts an uploaded old cover letter (PDF, DOCX, TXT, or OCR output)
 * into structured {@link CoverLetterContent} fields for editing, rewriting, and export.
 */
@Component
public class CoverLetterDocumentMapper {

    private static final Pattern EMAIL_PATTERN =
        Pattern.compile("[A-Za-z0-9._%+\\-]+@[A-Za-z0-9.\\-]+\\.[A-Za-z]{2,}");
    private static final Pattern PHONE_PATTERN =
        Pattern.compile("(?:\\+?\\d{1,3}[\\s.-]?)?(?:\\(\\d{3}\\)|\\d{3})[\\s.-]?\\d{3}[\\s.-]?\\d{4}");
    private static final Pattern LINKEDIN_PATTERN =
        Pattern.compile("(?:https?://)?(?:www\\.)?linkedin\\.com/in/[A-Za-z0-9_\\-]+/?", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE_PATTERN =
        Pattern.compile("^(?:(?:January|February|March|April|May|June|July|August|September|October|November|December|Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Oct|Nov|Dec)\\s+\\d{1,2},?\\s+\\d{4}|\\d{4}-\\d{2}-\\d{2}|\\d{1,2}/\\d{1,2}/\\d{4})$", Pattern.CASE_INSENSITIVE);
    private static final Pattern SALUTATION_PATTERN =
        Pattern.compile("^(?:dear|hello|hi|to)\\s+(.+?)[,:]?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CLOSING_PATTERN =
        Pattern.compile("^(?:sincerely|best\\s+regards|warm\\s+regards|kind\\s+regards|regards|respectfully|yours\\s+truly|thank\\s+you)[,.]?$", Pattern.CASE_INSENSITIVE);

    public CoverLetterContent fromParsedDocument(ParsedDocument doc) {
        if (doc == null || doc.rawText() == null || doc.rawText().isBlank()) {
            return CoverLetterContent.empty();
        }
        return fromRawText(doc.rawText());
    }

    public CoverLetterContent fromRawText(String rawText) {
        if (rawText == null || rawText.isBlank()) {
            return CoverLetterContent.empty();
        }

        List<String> lines = Arrays.stream(rawText.replace("\r\n", "\n").split("\n"))
            .map(String::strip)
            .toList();

        String email = firstMatch(EMAIL_PATTERN, rawText);
        String phone = firstMatch(PHONE_PATTERN, rawText);
        String linkedin = firstMatch(LINKEDIN_PATTERN, rawText);

        int salutationIdx = -1;
        int closingIdx = -1;
        int dateIdx = -1;
        String date = "";
        String salutation = "";
        String closing = "Sincerely,";

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (line.isBlank()) continue;

            if (dateIdx < 0 && DATE_PATTERN.matcher(line).matches()) {
                dateIdx = i;
                date = line;
                continue;
            }
            if (salutationIdx < 0 && SALUTATION_PATTERN.matcher(line).matches()) {
                salutationIdx = i;
                salutation = line.endsWith(",") || line.endsWith(":") ? line : line + ",";
                continue;
            }
            if (salutationIdx >= 0 && i > salutationIdx && CLOSING_PATTERN.matcher(line).matches()) {
                closingIdx = i;
                closing = line.endsWith(",") ? line : line + ",";
                break;
            }
        }

        // Extract header lines before date or salutation
        int headerEnd = dateIdx >= 0 ? dateIdx : (salutationIdx >= 0 ? salutationIdx : Math.min(lines.size(), 6));
        String fullName = "";
        String location = "";
        for (int i = 0; i < headerEnd; i++) {
            String line = lines.get(i);
            if (line.isBlank()) continue;
            if (fullName.isBlank() && !line.contains("@") && !PHONE_PATTERN.matcher(line).find()
                && !line.toLowerCase(Locale.ROOT).contains("linkedin.com") && line.length() <= 60) {
                fullName = line;
                continue;
            }
            if (location.isBlank()) {
                String locCandidate = extractLocationFromLine(line, email, phone, linkedin);
                if (!locCandidate.isBlank()) {
                    location = locCandidate;
                }
            }
        }

        // Extract recipient & company details between date and salutation
        String recipient = "";
        List<String> companyLines = new ArrayList<>();
        if (salutationIdx > 0) {
            int recipientStart = dateIdx >= 0 ? dateIdx + 1 : Math.min(headerEnd, salutationIdx);
            for (int i = recipientStart; i < salutationIdx; i++) {
                String line = lines.get(i);
                if (line.isBlank()) continue;
                if (recipient.isBlank()) {
                    recipient = line;
                } else {
                    companyLines.add(line);
                }
            }
        }

        if (recipient.isBlank() && !salutation.isBlank()) {
            Matcher m = SALUTATION_PATTERN.matcher(salutation);
            if (m.matches()) {
                recipient = m.group(1).strip();
            }
        }

        // Extract signature name if fullName was still blank
        if (fullName.isBlank() && closingIdx >= 0) {
            for (int i = closingIdx + 1; i < lines.size(); i++) {
                if (!lines.get(i).isBlank()) {
                    fullName = lines.get(i);
                    break;
                }
            }
        }

        // Extract body paragraphs
        int bodyStart = salutationIdx >= 0 ? salutationIdx + 1 : Math.min(lines.size(), headerEnd);
        int bodyEnd = closingIdx >= 0 ? closingIdx : lines.size();
        StringBuilder bodyBuilder = new StringBuilder();
        StringBuilder currentPara = new StringBuilder();
        for (int i = bodyStart; i < bodyEnd; i++) {
            String line = lines.get(i);
            if (line.isBlank()) {
                if (!currentPara.isEmpty()) {
                    if (!bodyBuilder.isEmpty()) bodyBuilder.append("\n\n");
                    bodyBuilder.append(currentPara.toString().strip());
                    currentPara.setLength(0);
                }
            } else {
                if (!currentPara.isEmpty()) currentPara.append(' ');
                currentPara.append(line);
            }
        }
        if (!currentPara.isEmpty()) {
            if (!bodyBuilder.isEmpty()) bodyBuilder.append("\n\n");
            bodyBuilder.append(currentPara.toString().strip());
        }

        String rawCompanyBlock = String.join("\n", companyLines);
        String resolvedCompanyName = CoverLetterTextSanitizer.cleanCompanyName("", rawCompanyBlock);
        String resolvedCompanyAddress = CoverLetterTextSanitizer.cleanCompanyAddress("", rawCompanyBlock, resolvedCompanyName);
        String resolvedCompanyDetails = CoverLetterTextSanitizer.cleanCompanyDetails(resolvedCompanyName, resolvedCompanyAddress, rawCompanyBlock);
        String cleanedBody = CoverLetterTextSanitizer.cleanProseBody(bodyBuilder.toString(), rawCompanyBlock, resolvedCompanyName);

        return new CoverLetterContent(
            fullName,
            email,
            phone,
            location,
            linkedin,
            date,
            recipient,
            resolvedCompanyDetails,
            salutation,
            cleanedBody,
            closing,
            resolvedCompanyName,
            resolvedCompanyAddress
        ).normalized();
    }

    private static String extractLocationFromLine(String line, String email, String phone, String linkedin) {
        if (line.contains("|")) {
            for (String token : line.split("\\|")) {
                String t = token.strip();
                if (!t.isBlank() && !t.contains("@") && !PHONE_PATTERN.matcher(t).find()
                    && !t.toLowerCase(Locale.ROOT).contains("linkedin") && t.length() <= 50) {
                    return t;
                }
            }
        }
        String cleaned = line;
        if (!email.isBlank()) cleaned = cleaned.replace(email, "");
        if (!phone.isBlank()) cleaned = cleaned.replace(phone, "");
        if (!linkedin.isBlank()) cleaned = cleaned.replace(linkedin, "");
        cleaned = cleaned.replaceAll("[|•]+", " ").strip();
        if (!cleaned.isBlank() && cleaned.length() <= 50 && cleaned.contains(",")) {
            return cleaned;
        }
        return "";
    }

    private static String firstMatch(Pattern p, String text) {
        Matcher m = p.matcher(text);
        return m.find() ? m.group().strip() : "";
    }
}
