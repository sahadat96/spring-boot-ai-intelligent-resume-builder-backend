package com.opticareer.app.modules.resume.domain;

import com.opticareer.app.modules.analysis.domain.AnalysisResult;
import com.opticareer.app.modules.analysis.domain.ParsedDocument;
import com.opticareer.app.modules.analysis.parsing.TextAnalyzer;
import com.opticareer.app.modules.analysis.scoring.DomainKeywordDictionary;
import com.opticareer.app.modules.analysis.scoring.ResumeScoreEngine;
import com.opticareer.app.modules.resume.domain.ResumeContent.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Deterministic Quick Tailor engine aligned with OptiCareer's truth-preservation contract:
 * never fabricates roles, degrees, dates, or unverified skills while maximizing ATS alignment
 * to a target job description.
 */
@Component
public class ResumeTailoringEngine {

    private record PassiveReplacement(Pattern pattern, String replacement) {}

    private static final List<PassiveReplacement> PASSIVE_OPENER_REPLACEMENTS = List.of(
        new PassiveReplacement(Pattern.compile("^(?i)helped\\s+(?:with|in)\\s+"), "Collaborated on "),
        new PassiveReplacement(Pattern.compile("^(?i)helped\\s+(?:to\\s+)?"), "Collaborated to "),
        new PassiveReplacement(Pattern.compile("^(?i)assisted\\s+(?:with|in)\\s+"), "Coordinated "),
        new PassiveReplacement(Pattern.compile("^(?i)assisted\\s+(?:to\\s+)?"), "Coordinated "),
        new PassiveReplacement(Pattern.compile("^(?i)handled\\s+"), "Managed "),
        new PassiveReplacement(Pattern.compile("^(?i)worked\\s+on\\s+"), "Executed "),
        new PassiveReplacement(Pattern.compile("^(?i)responsible\\s+for\\s+"), "Managed "),
        new PassiveReplacement(Pattern.compile("^(?i)tasked\\s+with\\s+"), "Delivered ")
    );

    private final ResumeScoreEngine scoreEngine;
    private final ResumeContentDocumentMapper documentMapper;

    public ResumeTailoringEngine(
            ResumeScoreEngine scoreEngine,
            ResumeContentDocumentMapper documentMapper) {
        this.scoreEngine = scoreEngine;
        this.documentMapper = documentMapper;
    }

    public record TailoringOutcome(
        ResumeContent tailoredContent,
        int scoreBefore,
        int scoreAfter,
        AnalysisResult beforeAnalysis,
        AnalysisResult afterAnalysis,
        List<ResumeChangeLogItem> changeLog
    ) {}

    public TailoringOutcome tailor(
            ResumeContent rawSource,
            String targetRole,
            String jobDescription) {
        ResumeContent source = rawSource != null ? rawSource.normalized() : ResumeContent.empty();
        String resolvedRole = resolveTargetRole(source, targetRole, jobDescription);

        ParsedDocument beforeDoc = documentMapper.toParsedDocument(source);
        AnalysisResult beforeAnalysis = scoreEngine.analyze(beforeDoc, resolvedRole, jobDescription);

        Set<String> targetTerms = extractTargetTerms(resolvedRole, jobDescription);
        String fullCandidateTextLower = beforeDoc.rawText().toLowerCase(Locale.ROOT);
        List<ResumeChangeLogItem> changes = new ArrayList<>();

        // 1. Align Contact headline / Career target cleanly
        Contact updatedContact = source.contact();
        if (!resolvedRole.isBlank() && !resolvedRole.equalsIgnoreCase(updatedContact.targetRoleTitle())) {
            updatedContact = new Contact(
                updatedContact.fullName(),
                resolvedRole,
                updatedContact.email(),
                updatedContact.phone(),
                updatedContact.city(),
                updatedContact.state(),
                updatedContact.zipCode(),
                updatedContact.country(),
                updatedContact.githubOrPortfolio(),
                updatedContact.linkedinUrl(),
                updatedContact.websiteUrl()
            );
        }

        CareerTarget updatedCareerTarget = new CareerTarget(
            resolvedRole,
            source.careerTarget().level(),
            source.careerTarget().workInterests(),
            source.careerTarget().opportunityPriorities()
        );

        // 2. Reorder & surface VERIFIED skills matching the job description
        SkillsSection updatedSkills = tailorSkills(source.skills(), targetTerms, fullCandidateTextLower, changes);

        // 3. Prioritize & polish experience bullets without fabricating metrics or employers
        List<ExperienceItem> updatedExperience = tailorExperience(source.experience(), targetTerms, changes);

        // 4. Target summary using verified skills, role, and experience
        String updatedSummary = tailorSummary(source, updatedContact, updatedSkills, resolvedRole, targetTerms, changes);

        ResumeContent candidateContent = new ResumeContent(
            updatedContact,
            updatedSummary,
            source.education(),
            updatedSkills,
            updatedExperience,
            source.projects(),
            updatedCareerTarget,
            source.certifications()
        ).normalized();

        ParsedDocument afterDoc = documentMapper.toParsedDocument(candidateContent);
        AnalysisResult afterAnalysis = scoreEngine.analyze(afterDoc, resolvedRole, jobDescription);

        if (!afterAnalysis.missingKeywords().isEmpty()) {
            List<String> topMissing = afterAnalysis.missingKeywords().stream().limit(5).toList();
            changes.add(new ResumeChangeLogItem(
                "KEYWORD_GAP",
                "Verified Keyword Gaps Flagged",
                "Target JD keywords not yet present on your resume (only add skills you genuinely possess): "
                    + String.join(", ", topMissing),
                "",
                String.join(", ", topMissing)
            ));
        }

        return new TailoringOutcome(
            candidateContent,
            beforeAnalysis.overallScore(),
            afterAnalysis.overallScore(),
            beforeAnalysis,
            afterAnalysis,
            changes
        );
    }

    private SkillsSection tailorSkills(
            SkillsSection sourceSkills,
            Set<String> targetTerms,
            String candidateTextLower,
            List<ResumeChangeLogItem> changes) {
        LinkedHashSet<String> existingCore = new LinkedHashSet<>(sourceSkills.coreSkills());
        LinkedHashSet<String> matchedVerified = new LinkedHashSet<>();
        LinkedHashSet<String> remainingCore = new LinkedHashSet<>();

        for (String skill : existingCore) {
            if (matchesAnyTerm(skill, targetTerms)) {
                matchedVerified.add(skill);
            } else {
                remainingCore.add(skill);
            }
        }

        // Surface JD terms that are ALREADY evidenced anywhere in candidate's uploaded text
        List<String> surfacedFromResume = new ArrayList<>();
        for (String term : targetTerms) {
            String lowerTerm = term.toLowerCase(Locale.ROOT);
            boolean alreadyPresent = existingCore.stream().anyMatch(s -> s.equalsIgnoreCase(term));
            if (!alreadyPresent && containsWholeTerm(candidateTextLower, lowerTerm)) {
                String canonical = canonicalizeSkill(term);
                matchedVerified.add(canonical);
                surfacedFromResume.add(canonical);
            }
        }

        List<String> reorderedCore = new ArrayList<>(matchedVerified);
        reorderedCore.addAll(remainingCore);

        if (!reorderedCore.equals(sourceSkills.coreSkills()) && !reorderedCore.isEmpty()) {
            String desc = !matchedVerified.isEmpty()
                ? "Placed verified target-matching skills (" + matchedVerified.stream().limit(5).collect(Collectors.joining(", ")) + ") first."
                : "Organized verified skills cleanly for ATS indexing.";
            if (!surfacedFromResume.isEmpty()) {
                desc += " Surfaced skills already evidenced in your history: " + String.join(", ", surfacedFromResume) + ".";
            }
            changes.add(new ResumeChangeLogItem(
                "SKILLS",
                "Skills Reordered",
                desc,
                String.join(", ", sourceSkills.coreSkills().stream().limit(6).toList()),
                String.join(", ", reorderedCore.stream().limit(6).toList())
            ));
        }

        return new SkillsSection(reorderedCore, sourceSkills.professionalSkills(), sourceSkills.languages(), sourceSkills.skillCategories());
    }

    private List<ExperienceItem> tailorExperience(
            List<ExperienceItem> experience,
            Set<String> targetTerms,
            List<ResumeChangeLogItem> changes) {
        if (experience.isEmpty()) return List.of();

        List<ExperienceItem> result = new ArrayList<>();
        int polishedCount = 0;
        boolean reorderedAny = false;

        for (ExperienceItem item : experience) {
            List<String> polished = new ArrayList<>();
            for (String b : item.bullets()) {
                String upgraded = strengthenPassiveOpener(b);
                if (!upgraded.equals(b)) {
                    polishedCount++;
                }
                polished.add(upgraded);
            }

            List<String> sorted = new ArrayList<>(polished);
            sorted.sort((a, b) -> Integer.compare(
                countTermHits(b, targetTerms),
                countTermHits(a, targetTerms)
            ));
            if (!sorted.equals(polished)) {
                reorderedAny = true;
            }

            result.add(new ExperienceItem(
                item.id(), item.jobTitle(), item.company(), item.employmentType(),
                item.customEmploymentType(), item.location(), item.startMonth(),
                item.startYear(), item.endMonth(), item.endYear(), item.currentlyWorking(),
                sorted, item.contextNote()
            ));
        }

        if (reorderedAny || polishedCount > 0) {
            changes.add(new ResumeChangeLogItem(
                "EXPERIENCE",
                "Experience Bullets Prioritized",
                "Ranked job-relevant experience bullets higher and refined " + polishedCount + " passive bullet opener(s) while preserving factual accuracy.",
                "",
                ""
            ));
        }
        return result;
    }

    private String tailorSummary(
            ResumeContent source,
            Contact contact,
            SkillsSection skills,
            String resolvedRole,
            Set<String> targetTerms,
            List<ResumeChangeLogItem> changes) {
        String existing = source.summary();
        String role = !resolvedRole.isBlank() ? resolvedRole : "Software & Cloud Engineer";

        List<String> topMatchedSkills = skills.coreSkills().stream()
            .filter(s -> matchesAnyTerm(s, targetTerms))
            .limit(5)
            .toList();
        if (topMatchedSkills.isEmpty()) {
            topMatchedSkills = skills.coreSkills().stream().limit(5).toList();
        }

        boolean needsTargetRewrite = existing.isBlank()
            || countTermHits(existing, targetTerms) < 2
            || (!resolvedRole.isBlank() && !existing.toLowerCase(Locale.ROOT).contains(resolvedRole.toLowerCase(Locale.ROOT)));

        if (!needsTargetRewrite) {
            return existing;
        }

        StringBuilder sb = new StringBuilder();
        sb.append("Results-driven ").append(role);
        if (!source.experience().isEmpty()) {
            ExperienceItem latest = source.experience().get(0);
            if (!latest.jobTitle().isBlank()) {
                sb.append(" with hands-on experience as ").append(latest.jobTitle());
                if (!latest.company().isBlank()) {
                    sb.append(" at ").append(latest.company());
                }
            }
        } else if (!source.education().isEmpty()) {
            EducationItem ed = source.education().get(0);
            if (!ed.degree().isBlank()) {
                sb.append(" with a ").append(ed.degree());
                if (!ed.fieldOfStudy().isBlank()) {
                    sb.append(" in ").append(ed.fieldOfStudy());
                }
            }
        }
        sb.append(".");
        if (!topMatchedSkills.isEmpty()) {
            sb.append(" Proven strengths across ").append(String.join(", ", topMatchedSkills)).append(".");
        }
        sb.append(" Focused on building reliable, scalable solutions aligned with ").append(role).append(" objectives.");

        String tailored = sb.toString().strip();
        changes.add(new ResumeChangeLogItem(
            "SUMMARY",
            "Summary Targeted",
            "Reframed professional summary around " + role + " using verified skills and experience.",
            existing,
            tailored
        ));
        return tailored;
    }

    private String resolveTargetRole(ResumeContent source, String explicitRole, String jd) {
        if (explicitRole != null && !explicitRole.isBlank()) {
            return explicitRole.strip();
        }
        if (jd != null && !jd.isBlank()) {
            String firstLine = jd.strip().split("\\R")[0].strip();
            // Extract concise role if first line starts with "<Role> at <Company>" or similar
            int atIdx = firstLine.toLowerCase(Locale.ROOT).indexOf(" at ");
            if (atIdx > 2 && atIdx <= 60) {
                return firstLine.substring(0, atIdx).strip();
            }
            if (firstLine.length() <= 60) {
                return firstLine;
            }
        }
        if (!source.careerTarget().targetRole().isBlank()) {
            return source.careerTarget().targetRole();
        }
        return source.contact().targetRoleTitle();
    }

    private Set<String> extractTargetTerms(String role, String jd) {
        String combined = ((role != null ? role : "") + "\n" + (jd != null ? jd : "")).strip();
        if (combined.isBlank()) {
            return Set.of();
        }
        String domain = DomainKeywordDictionary.detectDomain(combined);
        Set<String> domainKws = DomainKeywordDictionary.DOMAIN_KEYWORDS.getOrDefault(domain, Set.of());
        LinkedHashSet<String> terms = new LinkedHashSet<>(TextAnalyzer.extractKeywords(combined, "", domainKws, 20));
        String lowerCombined = combined.toLowerCase(Locale.ROOT);
        for (Set<String> kws : DomainKeywordDictionary.DOMAIN_KEYWORDS.values()) {
            for (String kw : kws) {
                if (containsWholeTerm(lowerCombined, kw)) {
                    terms.add(kw);
                }
            }
        }
        return terms;
    }

    public static String strengthenPassiveOpener(String bullet) {
        if (bullet == null || bullet.isBlank()) return "";
        String trimmed = bullet.strip();
        for (PassiveReplacement rule : PASSIVE_OPENER_REPLACEMENTS) {
            var matcher = rule.pattern().matcher(trimmed);
            if (matcher.find()) {
                return matcher.replaceFirst(rule.replacement()).strip();
            }
        }
        return trimmed;
    }

    private static int countTermHits(String text, Set<String> terms) {
        if (text == null || text.isBlank() || terms.isEmpty()) return 0;
        String lower = text.toLowerCase(Locale.ROOT);
        int hits = 0;
        for (String term : terms) {
            if (containsWholeTerm(lower, term.toLowerCase(Locale.ROOT))) {
                hits++;
            }
        }
        return hits;
    }

    private static boolean matchesAnyTerm(String skill, Set<String> terms) {
        String lowerSkill = skill.toLowerCase(Locale.ROOT).strip();
        for (String t : terms) {
            if (lowerSkill.equalsIgnoreCase(t) || lowerSkill.contains(t.toLowerCase(Locale.ROOT)) || t.toLowerCase(Locale.ROOT).contains(lowerSkill)) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsWholeTerm(String textLower, String termLower) {
        if (termLower.isBlank()) return false;
        return Pattern.compile("(?<![a-z0-9+#])" + Pattern.quote(termLower) + "(?![a-z0-9+#])").matcher(textLower).find();
    }

    private static String canonicalizeSkill(String raw) {
        String lower = raw.toLowerCase(Locale.ROOT);
        return switch (lower) {
            case "aws" -> "AWS";
            case "gcp" -> "GCP";
            case "ci/cd" -> "CI/CD";
            case "sql" -> "SQL";
            case "nosql" -> "NoSQL";
            case "rest api" -> "REST API";
            case "sre" -> "SRE";
            case "llm" -> "LLM";
            case "rag" -> "RAG";
            case "oop" -> "OOP";
            case "tdd" -> "TDD";
            case "html" -> "HTML";
            case "css" -> "CSS";
            case "jwt" -> "JWT";
            case "oauth2" -> "OAuth2";
            case "ui/ux" -> "UI/UX";
            case "seo" -> "SEO";
            case "kpi" -> "KPI";
            case "okr" -> "OKR";
            case "gpa" -> "GPA";
            default -> Arrays.stream(raw.split("\\s+"))
                .map(w -> w.isEmpty() ? w : Character.toUpperCase(w.charAt(0)) + w.substring(1))
                .collect(Collectors.joining(" "));
        };
    }
}
