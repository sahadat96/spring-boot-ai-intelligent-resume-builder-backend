package com.opticareer.app.modules.resume.domain;

import com.opticareer.app.modules.analysis.scoring.ActionVerbDictionary;
import com.opticareer.app.modules.analysis.scoring.DomainKeywordDictionary;
import com.opticareer.app.modules.dashboard.domain.CareerRoleCatalog;
import com.opticareer.app.modules.dashboard.domain.CareerRoleCatalog.RoleDefinition;
import com.opticareer.app.modules.resume.domain.ResumeContent.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Deterministic assistant engine powering every interactive AI/guidance action across the
 * 8-step Resume Builder wizard (free-tier instant execution and fallback for LLM enhancement).
 */
@Component
public class ResumeBuilderAssistantEngine {

    private static final Pattern NUMBER_PATTERN = Pattern.compile("\\d+(?:%|\\+|x|k|m|ms|s|\\s*(?:users|requests|servers|hours|days))?", Pattern.CASE_INSENSITIVE);

    private static final Map<String, Set<String>> INTEREST_DOMAIN_AFFINITY = Map.of(
        "working with data", Set.of("DATA_SCIENCE", "FINANCE"),
        "building technology", Set.of("SOFTWARE_ENGINEERING", "CLOUD_DEVOPS"),
        "helping people", Set.of("HEALTHCARE", "PRODUCT_DESIGN"),
        "communication ideas", Set.of("MARKETING", "PRODUCT_DESIGN"),
        "organizing projects", Set.of("BUSINESS_MANAGEMENT", "CLOUD_DEVOPS"),
        "solving business problems", Set.of("BUSINESS_MANAGEMENT", "FINANCE", "DATA_SCIENCE"),
        "designing or creating", Set.of("PRODUCT_DESIGN", "SOFTWARE_ENGINEERING")
    );

    public record ImprovedBullet(String original, String improved, String reason) {}

    public record SkillSuggestions(
        String targetDomain,
        List<String> recommendedCoreSkills,
        List<String> recommendedProfessionalSkills,
        String rationale
    ) {}

    public record StructuredProjectOutput(
        String projectName,
        String projectType,
        String role,
        String projectSummary,
        List<String> resumeBulletPoints,
        List<String> skillsIdentified
    ) {}

    public record CareerRoleSuggestion(
        String roleTitle,
        String domainLabel,
        int matchPercentage,
        String reason,
        List<String> topMatchedSkills,
        List<String> skillsToBuild
    ) {}

    public record SummaryOption(
        String style,
        String text,
        int wordCount
    ) {}

    public List<ImprovedBullet> improveBullets(
            List<String> bullets,
            String contextTitle,
            String targetRole) {
        if (bullets == null || bullets.isEmpty()) {
            return List.of();
        }

        List<ImprovedBullet> results = new ArrayList<>();
        for (String raw : bullets) {
            if (raw == null || raw.isBlank()) continue;
            String cleaned = raw.strip();
            String upgraded = ResumeTailoringEngine.strengthenPassiveOpener(cleaned);

            String firstWord = upgraded.split("\\s+")[0].replaceAll("[^a-zA-Z]", "").toLowerCase(Locale.ROOT);
            boolean startsWithStrongVerb = ActionVerbDictionary.isActionVerb(firstWord);
            boolean hasMetric = NUMBER_PATTERN.matcher(upgraded).find();

            if (!startsWithStrongVerb) {
                String fallbackVerb = isTechnicalContext(contextTitle, targetRole, upgraded) ? "Executed" : "Delivered";
                upgraded = fallbackVerb + " " + Character.toLowerCase(upgraded.charAt(0)) + upgraded.substring(1);
            }

            if (!upgraded.endsWith(".")) {
                upgraded = upgraded + ".";
            }

            String reason;
            if (!upgraded.equalsIgnoreCase(cleaned) && !hasMetric) {
                reason = "Upgraded to an ATS-strong action verb. Consider adding a verified metric (%, scale, or latency saved).";
            } else if (!upgraded.equalsIgnoreCase(cleaned)) {
                reason = "Replaced passive phrasing with a high-impact action verb while keeping all facts intact.";
            } else if (!hasMetric) {
                reason = "Strong action verb detected; consider adding a verified metric (%, count, or time saved) to boost impact.";
            } else {
                reason = "Bullet already opens with a strong action verb and measurable scope.";
            }

            results.add(new ImprovedBullet(cleaned, upgraded, reason));
        }
        return results;
    }

    public SkillSuggestions suggestSkills(ResumeContent rawContent, String targetRole, int limit) {
        ResumeContent content = rawContent != null ? rawContent.normalized() : ResumeContent.empty();
        int safeLimit = Math.max(3, Math.min(limit, 12));

        String combinedText = buildCandidateCorpus(content) + " " + (targetRole != null ? targetRole : "");
        String domain = DomainKeywordDictionary.detectDomain(combinedText);
        Set<String> existingLower = new HashSet<>();
        content.skills().coreSkills().forEach(s -> existingLower.add(s.toLowerCase(Locale.ROOT)));
        content.skills().professionalSkills().forEach(s -> existingLower.add(s.toLowerCase(Locale.ROOT)));

        LinkedHashSet<String> prioritizedPool = new LinkedHashSet<>();

        // Prioritize matched CareerRoleCatalog role definition first
        if (targetRole != null && !targetRole.isBlank()) {
            String lowerTarget = targetRole.toLowerCase(Locale.ROOT);
            for (RoleDefinition def : CareerRoleCatalog.ROLES) {
                if (def.title().toLowerCase(Locale.ROOT).contains(lowerTarget)
                    || lowerTarget.contains(def.title().toLowerCase(Locale.ROOT))) {
                    prioritizedPool.addAll(def.coreSkills());
                    prioritizedPool.addAll(def.supportingSkills());
                }
            }
        }
        prioritizedPool.addAll(DomainKeywordDictionary.DOMAIN_KEYWORDS.getOrDefault(domain, Set.of()));

        List<String> recommendedCore = prioritizedPool.stream()
            .filter(s -> !existingLower.contains(s.toLowerCase(Locale.ROOT)))
            .map(ResumeBuilderAssistantEngine::formatSkillName)
            .distinct()
            .limit(safeLimit)
            .toList();

        List<String> profPool = List.of(
            "Cross-functional Collaboration", "Agile / Scrum", "Technical Documentation",
            "Incident Response", "System Design", "Stakeholder Communication", "Code Review"
        );
        List<String> recommendedProf = profPool.stream()
            .filter(s -> !existingLower.contains(s.toLowerCase(Locale.ROOT)))
            .limit(Math.min(5, safeLimit))
            .toList();

        String rationale = "Suggested complementary skills aligned with "
            + (!targetRoleOrFallback(content, targetRole).isBlank() ? targetRoleOrFallback(content, targetRole) : domain)
            + " expectations — add only those you have hands-on familiarity with.";

        return new SkillSuggestions(domain, recommendedCore, recommendedProf, rationale);
    }

    public StructuredProjectOutput structureProject(
            String projectName,
            String projectType,
            String role,
            String whatDidYouDo,
            String result,
            List<String> toolsAndSkills) {
        String cleanRole = (role != null && !role.isBlank()) ? role.strip() : "Contributor";
        String cleanType = (projectType != null && !projectType.isBlank()) ? projectType.strip() : "Academic Project";
        String activity = (whatDidYouDo != null && !whatDidYouDo.isBlank()) ? whatDidYouDo.strip() : "";
        String outcome = (result != null && !result.isBlank()) ? result.strip() : "";
        List<String> tools = toolsAndSkills != null
            ? toolsAndSkills.stream().filter(s -> s != null && !s.isBlank()).map(String::strip).toList()
            : List.of();

        String resolvedName = (projectName != null && !projectName.isBlank())
            ? projectName.strip()
            : deriveProjectName(activity, tools);

        StringBuilder summary = new StringBuilder();
        summary.append(resolvedName).append(" (").append(cleanType).append(")");
        if (!activity.isBlank()) {
            summary.append(": ").append(capitalizeSentence(activity));
            if (!activity.endsWith(".")) summary.append(".");
        }
        if (!outcome.isBlank()) {
            summary.append(" Delivered ").append(Character.toLowerCase(outcome.charAt(0))).append(outcome.substring(1));
            if (!outcome.endsWith(".")) summary.append(".");
        }
        if (!tools.isEmpty()) {
            summary.append(" Built using ").append(String.join(", ", tools)).append(".");
        }

        List<String> bullets = new ArrayList<>();
        if (!activity.isBlank()) {
            String firstBullet = improveBullets(List.of(activity), resolvedName, cleanRole).stream()
                .findFirst()
                .map(ImprovedBullet::improved)
                .orElse(capitalizeSentence(activity));
            bullets.add(firstBullet);
        }
        if (!tools.isEmpty()) {
            bullets.add("Designed and implemented core workflow components utilizing " + String.join(", ", tools) + " as " + cleanRole + ".");
        }
        if (!outcome.isBlank()) {
            bullets.add("Achieved measurable outcome: " + capitalizeSentence(outcome) + (outcome.endsWith(".") ? "" : "."));
        } else {
            bullets.add("Collaborated cleanly through testing, documentation, and structured milestone reviews to deliver final output.");
        }

        LinkedHashSet<String> skills = new LinkedHashSet<>(tools);
        String combined = (activity + " " + outcome).toLowerCase(Locale.ROOT);
        for (Set<String> kws : DomainKeywordDictionary.DOMAIN_KEYWORDS.values()) {
            for (String kw : kws) {
                if (combined.contains(kw)) {
                    skills.add(formatSkillName(kw));
                }
            }
        }
        if (combined.contains("research")) skills.add("Research & Analysis");
        if (combined.contains("team") || combined.contains("present")) skills.add("Team Collaboration");
        if (combined.contains("excel") || combined.contains("data")) skills.add("Data Organization");

        return new StructuredProjectOutput(
            resolvedName,
            cleanType,
            cleanRole,
            summary.toString().strip(),
            bullets,
            skills.stream().limit(8).toList()
        );
    }

    public List<CareerRoleSuggestion> suggestCareerTargets(
            ResumeContent rawContent,
            List<String> workInterests,
            List<String> opportunityPriorities,
            int limit) {
        ResumeContent content = rawContent != null ? rawContent.normalized() : ResumeContent.empty();
        String corpus = buildCandidateCorpus(content).toLowerCase(Locale.ROOT);

        Set<String> candidateSkills = new HashSet<>();
        content.skills().coreSkills().forEach(s -> candidateSkills.add(s.toLowerCase(Locale.ROOT)));
        content.skills().professionalSkills().forEach(s -> candidateSkills.add(s.toLowerCase(Locale.ROOT)));

        Set<String> preferredDomains = new HashSet<>();
        if (workInterests != null) {
            for (String interest : workInterests) {
                if (interest == null) continue;
                INTEREST_DOMAIN_AFFINITY.getOrDefault(interest.toLowerCase(Locale.ROOT).strip(), Set.of())
                    .forEach(preferredDomains::add);
            }
        }

        List<CareerRoleSuggestion> suggestions = new ArrayList<>();
        for (RoleDefinition def : CareerRoleCatalog.ROLES) {
            List<String> matched = new ArrayList<>();
            List<String> gaps = new ArrayList<>();
            double coreHits = 0;

            for (String s : def.coreSkills()) {
                if (candidateSkills.contains(s) || corpus.contains(s)) {
                    coreHits += 1.0;
                    matched.add(formatSkillName(s));
                } else {
                    gaps.add(formatSkillName(s));
                }
            }
            double suppHits = 0;
            for (String s : def.supportingSkills()) {
                if (candidateSkills.contains(s) || corpus.contains(s)) {
                    suppHits += 1.0;
                    if (matched.size() < 6) matched.add(formatSkillName(s));
                }
            }

            double coreRatio = def.coreSkills().isEmpty() ? 0 : coreHits / def.coreSkills().size();
            double suppRatio = def.supportingSkills().isEmpty() ? 0 : suppHits / def.supportingSkills().size();
            double score = coreRatio * 68.0 + suppRatio * 20.0;

            if (preferredDomains.contains(def.domain())) {
                score += 14.0;
            }
            if (corpus.contains(def.title().toLowerCase(Locale.ROOT))) {
                score += 8.0;
            }

            int pct = Math.min(96, Math.max(24, (int) Math.round(score)));
            String reason = !matched.isEmpty()
                ? "Aligns with your skills in " + matched.stream().limit(3).collect(Collectors.joining(", "))
                    + (preferredDomains.contains(def.domain()) ? " and selected career interests." : ".")
                : "Matches your selected career direction in " + def.domainLabel() + ".";

            suggestions.add(new CareerRoleSuggestion(
                def.title(),
                def.domainLabel(),
                pct,
                reason,
                matched.stream().limit(5).toList(),
                gaps.stream().limit(4).toList()
            ));
        }

        suggestions.sort(
            Comparator.comparingInt(CareerRoleSuggestion::matchPercentage).reversed()
                .thenComparing(CareerRoleSuggestion::roleTitle)
        );
        return suggestions.stream().limit(Math.max(1, Math.min(limit, suggestions.size()))).toList();
    }

    public List<SummaryOption> generateSummaries(
            ResumeContent rawContent,
            String targetRole,
            String level) {
        ResumeContent content = rawContent != null ? rawContent.normalized() : ResumeContent.empty();
        String role = targetRoleOrFallback(content, targetRole);
        if (role.isBlank()) role = "Software Engineer";
        String expLevel = (level != null && !level.isBlank()) ? level.strip()
            : (!content.careerTarget().level().isBlank() ? content.careerTarget().level() : "Entry-Level");

        List<String> topSkills = content.skills().coreSkills().stream().limit(5).toList();
        if (topSkills.isEmpty()) {
            topSkills = List.of("scalable systems", "modern engineering tooling", "automated testing");
        }
        String skillPhrase = formatOxfordList(topSkills);

        String expContext = "";
        if (!content.experience().isEmpty()) {
            ExperienceItem exp = content.experience().get(0);
            if (!exp.jobTitle().isBlank()) {
                expContext = exp.jobTitle() + (!exp.company().isBlank() ? " experience at " + exp.company() : "");
            }
        }
        String eduContext = "";
        if (!content.education().isEmpty()) {
            EducationItem ed = content.education().get(0);
            if (!ed.degree().isBlank()) {
                eduContext = ed.degree() + (!ed.fieldOfStudy().isBlank() ? " in " + ed.fieldOfStudy() : "");
            }
        }

        String option1 = String.format(
            "Results-driven %s (%s) with hands-on expertise across %s. %sFocused on engineering reliable workflows, measurable delivery improvements, and maintainable production architecture.",
            role,
            expLevel,
            skillPhrase,
            !expContext.isBlank() ? "Brings practical background as " + expContext + ". " : ""
        ).replaceAll("\\s+", " ").strip();

        String option2 = String.format(
            "%s targeting %s opportunities with strong foundation in %s. %sPassionate about automating operational pipelines, elevating code quality, and collaborating across engineering teams to ship dependable systems.",
            !eduContext.isBlank() ? capitalizeSentence(eduContext) + " candidate" : "Technical specialist",
            role,
            skillPhrase,
            !expContext.isBlank() ? "Proven delivery in " + expContext + ". " : ""
        ).replaceAll("\\s+", " ").strip();

        String option3 = String.format(
            "%s experienced in designing, testing, and operating solutions built with %s. Dedicated to continuous reliability, clear technical communication, and measurable business impact in fast-paced environments.",
            role,
            skillPhrase
        ).replaceAll("\\s+", " ").strip();

        return List.of(
            new SummaryOption("Results-Driven", option1, countWords(option1)),
            new SummaryOption("Technical Specialist", option2, countWords(option2)),
            new SummaryOption("Concise ATS", option3, countWords(option3))
        );
    }

    private String targetRoleOrFallback(ResumeContent content, String explicit) {
        if (explicit != null && !explicit.isBlank()) return explicit.strip();
        if (!content.careerTarget().targetRole().isBlank()) return content.careerTarget().targetRole();
        return content.contact().targetRoleTitle();
    }

    private String buildCandidateCorpus(ResumeContent c) {
        StringBuilder sb = new StringBuilder();
        sb.append(c.contact().targetRoleTitle()).append(" ");
        sb.append(c.summary()).append(" ");
        c.experience().forEach(e -> {
            sb.append(e.jobTitle()).append(" ").append(e.company()).append(" ");
            e.bullets().forEach(b -> sb.append(b).append(" "));
        });
        c.projects().forEach(p -> {
            sb.append(p.projectName()).append(" ").append(p.summary()).append(" ");
            p.toolsAndSkills().forEach(t -> sb.append(t).append(" "));
            p.bullets().forEach(b -> sb.append(b).append(" "));
        });
        c.education().forEach(ed -> {
            sb.append(ed.degree()).append(" ").append(ed.fieldOfStudy()).append(" ").append(ed.specialization()).append(" ");
            ed.relevantCoursework().forEach(cw -> sb.append(cw).append(" "));
        });
        c.skills().coreSkills().forEach(s -> sb.append(s).append(" "));
        return sb.toString();
    }

    private static String deriveProjectName(String activity, List<String> tools) {
        if (!tools.isEmpty()) {
            return formatSkillName(tools.get(0)) + " Applied Project";
        }
        String lower = activity.toLowerCase(Locale.ROOT);
        if (lower.contains("research") || lower.contains("data")) return "Research & Data Analysis Project";
        if (lower.contains("api") || lower.contains("backend")) return "Backend Service Architecture";
        if (lower.contains("cloud") || lower.contains("docker")) return "Cloud Automation Workflow";
        return "Applied Technical Project";
    }

    private static boolean isTechnicalContext(String context, String role, String text) {
        String all = ((context != null ? context : "") + " " + (role != null ? role : "") + " " + text).toLowerCase(Locale.ROOT);
        return all.contains("api") || all.contains("cloud") || all.contains("linux") || all.contains("docker")
            || all.contains("java") || all.contains("python") || all.contains("ci/cd") || all.contains("code")
            || all.contains("engineer") || all.contains("developer") || all.contains("system");
    }

    private static String capitalizeSentence(String s) {
        if (s == null || s.isBlank()) return "";
        String t = s.strip();
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static String formatOxfordList(List<String> items) {
        if (items.size() == 1) return items.get(0);
        if (items.size() == 2) return items.get(0) + " and " + items.get(1);
        return String.join(", ", items.subList(0, items.size() - 1)) + ", and " + items.get(items.size() - 1);
    }

    private static int countWords(String text) {
        if (text == null || text.isBlank()) return 0;
        return text.trim().split("\\s+").length;
    }

    private static String formatSkillName(String kw) {
        String lower = kw.toLowerCase(Locale.ROOT);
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
            case "ui/ux" -> "UI/UX";
            case "jwt" -> "JWT";
            case "oauth2" -> "OAuth2";
            default -> Arrays.stream(kw.split("\\s+"))
                .map(w -> w.isEmpty() ? w : Character.toUpperCase(w.charAt(0)) + w.substring(1))
                .collect(Collectors.joining(" "));
        };
    }
}
