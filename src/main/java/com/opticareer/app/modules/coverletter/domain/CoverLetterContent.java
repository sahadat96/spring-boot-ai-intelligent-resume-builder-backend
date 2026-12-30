package com.opticareer.app.modules.coverletter.domain;

import io.swagger.v3.oas.annotations.media.Schema;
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
@Schema(name = "CoverLetterContent", description = "Structured Cover Letter content payload supporting explicit companyName and companyAddress alongside legacy companyDetails.")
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
    String closing,
    @Schema(description = "Clean employer/company name without description blurbs (e.g. 'Faraday Future')", example = "Faraday Future")
    String companyName,
    @Schema(description = "Clean street address or city/state line(s) for the recipient block", example = "18455 S. Figueroa St, Gardena, CA 90248")
    String companyAddress
) {
    private static final DateTimeFormatter DISPLAY_DATE =
        DateTimeFormatter.ofPattern("MMMM d, yyyy", Locale.ENGLISH);

    /**
     * Backwards-compatible 11-argument constructor for legacy callers; companyName/companyAddress
     * are derived cleanly when {@link #normalized()} runs.
     */
    public CoverLetterContent(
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
            String closing) {
        this(fullName, email, phone, location, linkedinUrl, date, recipient, companyDetails, salutation, coverBody, closing, "", "");
    }

    public static CoverLetterContent empty() {
        return new CoverLetterContent(
            "", "", "", "", "",
            LocalDate.now().format(DISPLAY_DATE),
            "Hiring Manager",
            "",
            "Dear Hiring Manager,",
            "",
            "Sincerely,",
            "",
            ""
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
        String cleanRecipient = CoverLetterTextSanitizer.cleanRecipient(recipient);
        String resolvedCompanyName = CoverLetterTextSanitizer.cleanCompanyName(companyName, companyDetails);
        String resolvedCompanyAddress = CoverLetterTextSanitizer.cleanCompanyAddress(companyAddress, companyDetails, resolvedCompanyName);
        String resolvedCompanyDetails = CoverLetterTextSanitizer.cleanCompanyDetails(resolvedCompanyName, resolvedCompanyAddress, companyDetails);
        String cleanSalutation = CoverLetterTextSanitizer.cleanSalutation(salutation, cleanRecipient);
        String cleanBody = coverBody == null ? "" : coverBody.replace("\r\n", "\n").strip();
        String cleanClosing = CoverLetterTextSanitizer.cleanClosing(closing);

        return new CoverLetterContent(
            cleanName,
            cleanEmail,
            cleanPhone,
            cleanLocation,
            cleanLinkedin,
            cleanDate,
            cleanRecipient,
            resolvedCompanyDetails,
            cleanSalutation,
            cleanBody,
            cleanClosing,
            resolvedCompanyName,
            resolvedCompanyAddress
        );
    }

    public CoverLetterContent withCompany(String nextCompanyName, String nextCompanyAddress, String nextCompanyDetails) {
        return new CoverLetterContent(
            fullName, email, phone, location, linkedinUrl, date, recipient,
            nextCompanyDetails, salutation, coverBody, closing,
            nextCompanyName, nextCompanyAddress
        ).normalized();
    }

    public CoverLetterContent withLetterText(String nextSalutation, String nextBody, String nextClosing) {
        return new CoverLetterContent(
            fullName, email, phone, location, linkedinUrl, date, recipient,
            companyDetails, nextSalutation, nextBody, nextClosing,
            companyName, companyAddress
        ).normalized();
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

    /**
     * Returns clean lines for the recipient address block: {@code companyName} followed by
     * {@code companyAddress} line(s). Never returns raw multi-sentence descriptions or
     * {@code "The Company: ..."} prefixes.
     */
    public List<String> companyLines() {
        String safeName = CoverLetterTextSanitizer.cleanCompanyName(companyName, companyDetails);
        String safeAddress = CoverLetterTextSanitizer.cleanCompanyAddress(companyAddress, companyDetails, safeName);

        List<String> lines = new ArrayList<>();
        if (!safeName.isBlank()) {
            lines.add(safeName);
        }
        if (!safeAddress.isBlank()) {
            for (String addrLine : safeAddress.split("\\R")) {
                String trimmed = addrLine.strip();
                if (!trimmed.isBlank() && !trimmed.equalsIgnoreCase(safeName)) {
                    lines.add(trimmed);
                }
            }
        }
        return lines;
    }

    public String resolvedCompanyName() {
        return CoverLetterTextSanitizer.cleanCompanyName(companyName, companyDetails);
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
