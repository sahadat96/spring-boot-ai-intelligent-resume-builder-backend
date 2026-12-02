package com.opticareer.app.modules.coverletter.domain;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Authoritative structured Cover Letter payload stored in JSONB, edited in the Live Preview editor,
 * scored for ATS & relevance, and rendered cleanly into PDF and DOCX.
 */
public record CoverLetterContent(
    String fullName,
    String email,
    String phone,
    String location,
    String linkedinUrl,
    String date,
    String recipient,
    String companyDetails,
    String salutation,
    String coverBody,
    String closing
) {
    private static final DateTimeFormatter DISPLAY_DATE =
        DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH);

    public static CoverLetterContent empty() {
        return new CoverLetterContent(
            "", "", "", "", "",
            LocalDate.now().format(DISPLAY_DATE),
            "Hiring Manager",
            "",
            "Dear Hiring Manager,",
            "",
            "Sincerely,"
        );
    }

    public CoverLetterContent normalized() {
        String cleanName = clean(fullName);
        String cleanEmail = clean(email);
        String cleanPhone = clean(phone);
        String cleanLocation = clean(location);
        String cleanLinkedin = clean(linkedinUrl);
        String cleanDate = clean(date);
        if (cleanDate.isBlank()) {
            cleanDate = LocalDate.now().format(DISPLAY_DATE);
        }
        String cleanRecipient = clean(recipient);
        if (cleanRecipient.isBlank()) {
            cleanRecipient = "Hiring Manager";
        }
        String cleanCompany = clean(companyDetails);
        String cleanSalutation = clean(salutation);
        if (cleanSalutation.isBlank()) {
            cleanSalutation = "Dear " + cleanRecipient + ",";
        }
        String cleanBody = coverBody == null ? "" : coverBody.replace("\r\n", "\n").strip();
        String cleanClosing = clean(closing);
        if (cleanClosing.isBlank()) {
            cleanClosing = "Sincerely,";
        }
        return new CoverLetterContent(
            cleanName,
            cleanEmail,
            cleanPhone,
            cleanLocation,
            cleanLinkedin,
            cleanDate,
            cleanRecipient,
            cleanCompany,
            cleanSalutation,
            cleanBody,
            cleanClosing
        );
    }

    public List<String> bodyParagraphs() {
        if (coverBody == null || coverBody.isBlank()) {
            return List.of();
        }
        return Arrays.stream(coverBody.replace("\r\n", "\n").split("\\n\\s*\\n"))
            .map(String::strip)
            .filter(p -> !p.isBlank())
            .toList();
    }

    public List<String> companyLines() {
        if (companyDetails == null || companyDetails.isBlank()) {
            return List.of();
        }
        // Supports "ABC Technologies, Los Angeles, CA" or "CloudCore · Series C · Austin, TX" or newline-separated
        if (companyDetails.contains("\n")) {
            return Arrays.stream(companyDetails.split("\\R"))
                .map(String::strip)
                .filter(s -> !s.isBlank())
                .toList();
        }
        if (companyDetails.contains("·")) {
            return Arrays.stream(companyDetails.split("·"))
                .map(String::strip)
                .filter(s -> !s.isBlank())
                .toList();
        }
        int commaIdx = companyDetails.indexOf(',');
        if (commaIdx > 0 && commaIdx < companyDetails.length() - 1) {
            List<String> lines = new ArrayList<>();
            lines.add(companyDetails.substring(0, commaIdx).strip());
            lines.add(companyDetails.substring(commaIdx + 1).strip());
            return lines;
        }
        return List.of(companyDetails.strip());
    }

    public List<String> contactTokens() {
        List<String> tokens = new ArrayList<>();
        if (!clean(location).isBlank()) tokens.add(clean(location));
        if (!clean(phone).isBlank()) tokens.add(clean(phone));
        if (!clean(email).isBlank()) tokens.add(clean(email));
        if (!clean(linkedinUrl).isBlank()) tokens.add(clean(linkedinUrl));
        return tokens;
    }

    private static String clean(String v) {
        return v == null ? "" : v.strip();
    }
}
