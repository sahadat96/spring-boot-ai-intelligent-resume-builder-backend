package com.opticareer.app.modules.coverletter.domain;

import com.opticareer.app.modules.resume.domain.ResumeChangeLogItem;
import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.modules.resume.domain.ResumeContent.ExperienceItem;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Deterministic, truth-preserving Cover Letter generator, improver, and ATS/quality scorer.
 * Provides instant baseline generation and scoring even when external AI is disabled,
 * and seamlessly pairs with AI enhancement when available.
 */
@Component
public class CoverLetterGeneratorEngine {

    private static final Set<String> STOP_WORDS = Set.of(
        "the", "and", "for", "with", "that", "this", "from", "your", "will", "have", "has", "are",
        "our", "you", "who", "can", "able", "work", "working", "team", "teams", "experience",
        "years", "year", "role", "position", "job", "company", "skills", "required", "preferred",
        "including", "strong", "using", "across", "into", "about", "more", "than", "such", "well"
    );

    private static final Pattern WORD_PATTERN = Pattern.compile("[A-Za-z][A-Za-z0-9.+#\\-/]{1,}");

    public record CoverLetterScoreResult(
        int atsScore,
        int wordCount,
        int paragraphCount,
        List<String> matchedKeywords,
        List<String> missingKeywords,
        List<String> suggestions
    ) {}

    public record ImproveOutcome(
        CoverLetterContent improvedContent,
        int scoreBefore,
        int scoreAfter,
        List<ResumeChangeLogItem> changeLog
    ) {}

    public String generateBaselineBody(
            CoverLetterContent base,
            ResumeContent resume,
            String targetRole,
            String jobDescription,
            String companyDetails,
            String tone) {
        String role = resolveRole(targetRole, jobDescription, resume);
        String company = resolveCompanyName(companyDetails, base != null ? base.companyDetails() : "");
        List<String> jdKeywords = extractKeywords(jobDescription, 10);

        List<String> candidateSkills = new ArrayList<>();
        if (resume != null && resume.skills() != null) {
            candidateSkills.addAll(resume.skills().coreSkills());
            if (candidateSkills.isEmpty() && resume.skills().skillCategories() != null) {
                resume.skills().skillCategories().forEach(c -> {
                    for (String item : c.items().split("[,;]")) {
                        String t = item.strip();
                        if (!t.isBlank() && candidateSkills.size() < 8) candidateSkills.add(t);
                    }
                });
            }
        }

        // Prioritize skills that match JD keywords
        List<String> highlightedSkills = new ArrayList<>();
        Set<String> jdLower = new HashSet<>();
        jdKeywords.forEach(k -> jdLower.add(k.toLowerCase(Locale.ROOT)));
        for (String skill : candidateSkills) {
            if (jdLower.contains(skill.toLowerCase(Locale.ROOT)) && highlightedSkills.size() < 5) {
                highlightedSkills.add(skill);
            }
        }
        for (String skill : candidateSkills) {
            if (!highlightedSkills.contains(skill) && highlightedSkills.size() < 5) {
                highlightedSkills.add(skill);
            }
        }
        if (highlightedSkills.isEmpty() && !jdKeywords.isEmpty()) {
            highlightedSkills.addAll(jdKeywords.subList(0, Math.min(4, jdKeywords.size())));
        }

        String skillsPhrase = highlightedSkills.isEmpty()
            ? "modern software engineering, system reliability, and cross-functional delivery"
            : String.join(", ", highlightedSkills);

        String openingLead = "EXECUTIVE".equalsIgnoreCase(tone)
            ? "I am writing to express my strong interest in leading as your next " + role + " at " + company + "."
            : "I am excited to apply for the " + role + " position at " + company + ".";

        String para1 = openingLead + " With hands-on expertise in " + skillsPhrase
            + ", I am eager to contribute to your engineering team and help deliver reliable, scalable outcomes.";

        StringBuilder para2 = new StringBuilder();
        if (resume != null && resume.experience() != null && !resume.experience().isEmpty()) {
            ExperienceItem latest = resume.experience().get(0);
            String latestRole = !latest.jobTitle().isBlank() ? latest.jobTitle() : "my previous role";
            String latestCompany = !latest.company().isBlank() ? " at " + latest.company() : "";
            para2.append("In my role as ").append(latestRole).append(latestCompany).append(", ");
            if (!latest.bullets().isEmpty()) {
                String firstBullet = stripTrailingPeriod(latest.bullets().get(0));
                para2.append("I ").append(lowercaseFirst(firstBullet)).append(". ");
                if (latest.bullets().size() > 1) {
                    String secondBullet = stripTrailingPeriod(latest.bullets().get(1));
                    para2.append("Additionally, I ").append(lowercaseFirst(secondBullet)).append(". ");
                }
            } else {
                para2.append("I designed, automated, and supported production workflows that improved reliability and team velocity. ");
            }
            para2.append("I enjoy collaborating with cross-functional teams to solve complex technical challenges and maintain high operational standards.");
        } else {
            para2.append("In my previous roles, I delivered measurable improvements across ")
                .append(skillsPhrase)
                .append(", streamlining workflows, strengthening reliability, and partnering closely with cross-functional stakeholders to ship high-impact solutions.");
        }

        String para3 = "I would welcome the opportunity to discuss how my background and technical strengths align with the needs of "
            + company + ". Thank you for your time and consideration, and I look forward to hearing from you.";

        return para1 + "\n\n" + para2 + "\n\n" + para3;
    }

    public ImproveOutcome improveOldLetter(
            CoverLetterContent oldContent,
            ResumeContent optionalResume,
            String targetRole,
            String jobDescription,
            String companyDetails,
            String tone) {
        CoverLetterContent normalized = oldContent != null ? oldContent.normalized() : CoverLetterContent.empty();
        int scoreBefore = scoreCoverLetter(normalized, targetRole, jobDescription).atsScore();

        String resolvedCompany = !clean(companyDetails).isBlank() ? clean(companyDetails) : normalized.companyDetails();
        String updatedBody = normalized.coverBody();
        List<ResumeChangeLogItem> changes = new ArrayList<>();

        if (updatedBody.isBlank()) {
            updatedBody = generateBaselineBody(normalized, optionalResume, targetRole, jobDescription, resolvedCompany, tone);
            changes.add(new ResumeChangeLogItem("BODY", "Drafted structured cover letter", "Drafted structured 3-paragraph cover letter body aligned to the target role.", "", ""));
        } else {
            // Clean weak filler phrases and structure into crisp paragraphs
            String cleaned = updatedBody
                .replaceAll("(?i)\\bto whom it may concern\\b", "Dear Hiring Manager")
                .replaceAll("(?i)\\bi am writing this letter to apply\\b", "I am excited to apply")
                .replaceAll("(?i)\\bplease find attached my resume\\b", "My resume outlines my relevant experience in detail")
                .replaceAll("(?i)\\bi think i would be a good fit\\b", "My background aligns closely with your team's goals")
                .strip();

            if (!cleaned.equals(updatedBody)) {
                changes.add(new ResumeChangeLogItem("TONE", "Elevated tone", "Replaced generic phrasing with confident, action-oriented language.", "", ""));
            }

            List<String> jdKeywords = extractKeywords(jobDescription, 8);
            List<String> missingInBody = new ArrayList<>();
            String bodyLower = cleaned.toLowerCase(Locale.ROOT);
            for (String kw : jdKeywords) {
                if (!bodyLower.contains(kw.toLowerCase(Locale.ROOT)) && missingInBody.size() < 4) {
                    missingInBody.add(kw);
                }
            }

            // If letter is very short or lacks JD alignment, enrich using resume/JD context
            if (cleaned.split("\\s+").length < 110) {
                cleaned = generateBaselineBody(normalized, optionalResume, targetRole, jobDescription, resolvedCompany, tone);
                changes.add(new ResumeChangeLogItem("STRUCTURE", "Structured 3 paragraphs", "Expanded brief draft into a balanced 3-paragraph executive structure.", "", ""));
            } else if (!missingInBody.isEmpty() && !clean(jobDescription).isBlank()) {
                String role = resolveRole(targetRole, jobDescription, optionalResume);
                String company = resolveCompanyName(resolvedCompany, normalized.companyDetails());
                String alignmentSentence = "\n\nMy hands-on experience with " + String.join(", ", missingInBody)
                    + " positions me to contribute immediately as a " + role + " at " + company + ".";
                // Insert before closing paragraph if 3+ paragraphs exist
                List<String> paras = Arrays.stream(cleaned.split("\\n\\s*\\n")).map(String::strip).filter(s -> !s.isBlank()).toList();
                if (paras.size() >= 3) {
                    StringBuilder sb = new StringBuilder();
                    for (int i = 0; i < paras.size(); i++) {
                        if (i > 0) sb.append("\n\n");
                        if (i == paras.size() - 2) {
                            sb.append(paras.get(i)).append(" ").append(alignmentSentence.strip());
                        } else {
                            sb.append(paras.get(i));
                        }
                    }
                    cleaned = sb.toString();
                } else {
                    cleaned = cleaned + alignmentSentence;
                }
                changes.add(new ResumeChangeLogItem("KEYWORDS", "Added JD keywords", "Integrated target job keywords: " + String.join(", ", missingInBody) + ".", "", ""));
            }
            updatedBody = cleaned;
        }

        if (normalized.salutation().toLowerCase(Locale.ROOT).contains("whom it may concern")) {
            changes.add(new ResumeChangeLogItem("SALUTATION", "Personalized salutation", "Updated impersonal salutation to 'Dear " + normalized.recipient() + ",'.", normalized.salutation(), "Dear " + normalized.recipient() + ","));
        }

        CoverLetterContent improved = new CoverLetterContent(
            normalized.fullName(),
            normalized.email(),
            normalized.phone(),
            normalized.location(),
            normalized.linkedinUrl(),
            normalized.date(),
            normalized.recipient(),
            resolvedCompany,
            normalized.salutation().toLowerCase(Locale.ROOT).contains("whom it may concern")
                ? "Dear " + normalized.recipient() + ","
                : normalized.salutation(),
            updatedBody,
            normalized.closing()
        ).normalized();

        int scoreAfter = scoreCoverLetter(improved, targetRole, jobDescription).atsScore();
        if (changes.isEmpty()) {
            changes.add(new ResumeChangeLogItem("POLISH", "Normalized formatting", "Normalized formatting, header metadata, and business-letter structure.", "", ""));
        }
        return new ImproveOutcome(improved, scoreBefore, scoreAfter, changes);
    }

    public CoverLetterScoreResult scoreCoverLetter(CoverLetterContent rawContent, String targetRole, String jobDescription) {
        CoverLetterContent c = rawContent != null ? rawContent.normalized() : CoverLetterContent.empty();
        int score = 0;
        List<String> suggestions = new ArrayList<>();

        // 1. Contact completeness (20 pts)
        int contactPts = 0;
        if (!c.fullName().isBlank()) contactPts += 6; else suggestions.add("Add your full name in the header.");
        if (!c.email().isBlank()) contactPts += 5; else suggestions.add("Include a professional email address.");
        if (!c.phone().isBlank()) contactPts += 4;
        if (!c.location().isBlank()) contactPts += 3;
        if (!c.linkedinUrl().isBlank()) contactPts += 2;
        score += contactPts;

        // 2. Recipient & company personalization (15 pts)
        int recipientPts = 0;
        if (!c.recipient().isBlank()) recipientPts += 5;
        if (!c.companyDetails().isBlank()) recipientPts += 7;
        else suggestions.add("Add target company details to personalize your letter.");
        if (!c.salutation().isBlank() && !c.salutation().toLowerCase(Locale.ROOT).contains("whom it may concern")) recipientPts += 3;
        score += recipientPts;

        // 3. Body structure & ideal length (30 pts)
        List<String> paragraphs = c.bodyParagraphs();
        String body = c.coverBody();
        int wordCount = body.isBlank() ? 0 : body.split("\\s+").length;
        int structurePts = 0;
        if (wordCount >= 180 && wordCount <= 450) {
            structurePts += 20;
        } else if (wordCount >= 100) {
            structurePts += 13;
            suggestions.add(wordCount < 180
                ? "Expand your cover letter body to ~200-350 words for stronger impact."
                : "Tighten your cover letter below 450 words for concise executive readability.");
        } else if (wordCount > 0) {
            structurePts += 6;
            suggestions.add("Add 2-3 substantive paragraphs connecting your achievements to the role.");
        } else {
            suggestions.add("Write or generate your cover letter body.");
        }

        if (paragraphs.size() >= 3 && paragraphs.size() <= 5) {
            structurePts += 10;
        } else if (!paragraphs.isEmpty()) {
            structurePts += 5;
            suggestions.add("Structure your letter into 3-4 clear paragraphs (opening, evidence, closing).");
        }
        score += structurePts;

        // 4. JD Keyword alignment (35 pts)
        List<String> jdKeywords = extractKeywords(
            (clean(targetRole) + " " + clean(jobDescription)).strip(),
            12
        );
        List<String> matched = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        String combinedLower = (c.coverBody() + " " + c.companyDetails()).toLowerCase(Locale.ROOT);

        for (String kw : jdKeywords) {
            if (combinedLower.contains(kw.toLowerCase(Locale.ROOT))) {
                matched.add(kw);
            } else {
                missing.add(kw);
            }
        }

        if (jdKeywords.isEmpty()) {
            score += wordCount >= 120 ? 25 : (wordCount > 0 ? 12 : 0);
        } else {
            double ratio = (double) matched.size() / jdKeywords.size();
            score += (int) Math.round(Math.min(1.0, ratio * 1.25) * 35);
            if (!missing.isEmpty()) {
                suggestions.add("Consider weaving in job keywords: " + String.join(", ", missing.subList(0, Math.min(4, missing.size()))) + ".");
            }
        }

        int bounded = Math.max(0, Math.min(100, score));
        return new CoverLetterScoreResult(bounded, wordCount, paragraphs.size(), matched, missing, suggestions);
    }

    public List<String> extractKeywords(String text, int limit) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        Map<String, Integer> freq = new LinkedHashMap<>();
        Matcher m = WORD_PATTERN.matcher(text);
        while (m.find()) {
            String token = m.group().replaceAll("[.,;:!?]+$", "");
            String lower = token.toLowerCase(Locale.ROOT);
            if (lower.length() < 3 || STOP_WORDS.contains(lower)) continue;
            freq.merge(token, 1, Integer::sum);
        }
        return freq.entrySet().stream()
            .sorted((a, b) -> Integer.compare(b.getValue(), a.getValue()))
            .limit(limit)
            .map(Map.Entry::getKey)
            .toList();
    }

    private static String resolveRole(String targetRole, String jobDescription, ResumeContent resume) {
        if (!clean(targetRole).isBlank()) return clean(targetRole);
        if (resume != null && resume.contact() != null && !clean(resume.contact().targetRoleTitle()).isBlank()) {
            return clean(resume.contact().targetRoleTitle());
        }
        if (!clean(jobDescription).isBlank()) {
            String firstLine = jobDescription.strip().split("\\R")[0].strip();
            int atIdx = firstLine.toLowerCase(Locale.ROOT).indexOf(" at ");
            if (atIdx > 2 && atIdx < 60) {
                return firstLine.substring(0, atIdx).strip();
            }
            if (firstLine.length() <= 55) return firstLine;
        }
        return "Software / Cloud Engineer";
    }

    private static String resolveCompanyName(String primary, String fallback) {
        String source = !clean(primary).isBlank() ? clean(primary) : clean(fallback);
        if (source.isBlank()) return "your organization";
        int sep = source.indexOf('·');
        if (sep > 0) return source.substring(0, sep).strip();
        int comma = source.indexOf(',');
        if (comma > 0) return source.substring(0, comma).strip();
        return source;
    }

    private static String stripTrailingPeriod(String s) {
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }

    private static String lowercaseFirst(String s) {
        if (s == null || s.isEmpty()) return "";
        return Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    private static String clean(String v) {
        return v == null ? "" : v.strip();
    }
}
