package com.opticareer.app.modules.careertarget.domain;

import com.opticareer.app.modules.analysis.AnalysisApi.CompletedAnalysisSnapshot;
import com.opticareer.app.modules.careertarget.domain.CareerTargetMarketMatrix.RoleMarketProfile;
import com.opticareer.app.modules.careertarget.domain.CareerTargetMarketMatrix.StateDemand;
import com.opticareer.app.modules.dashboard.domain.CareerRoleCatalog;
import com.opticareer.app.modules.dashboard.domain.CareerRoleCatalog.RoleDefinition;
import java.util.*;
import org.springframework.stereotype.Component;

/**
 * Multi-factor weighted Career Target scoring matrix:
 * 50% Core Skill Coverage + 20% Supporting Skill Coverage + 15% Role/Domain Alignment + 15% ATS Readiness.
 */
@Component
public class CareerTargetScoringEngine {

    public record SignalPill(String label, String tone) {}

    public record RankedRoleTarget(
        String roleTitle,
        String domain,
        int matchPercentage,
        int coreMatchedCount,
        int coreTotalCount,
        String salaryLabel,
        String demandLevel,
        String competitionLevel,
        String growthRate,
        String summary,
        List<String> matchedCoreSkills,
        List<String> missingCoreSkills,
        List<SignalPill> internationalSignals,
        List<StateDemand> topStates
    ) {}

    public List<RankedRoleTarget> rankRoles(CompletedAnalysisSnapshot snapshot, String profileHeadline, int limit) {
        Set<String> candidateTokens = collectCandidateTokens(snapshot);
        String rawLower = snapshot.extractedText() != null ? snapshot.extractedText().toLowerCase(Locale.ROOT) : "";
        String explicitRoleLower = (snapshot.targetRole() != null ? snapshot.targetRole() : "").toLowerCase(Locale.ROOT);
        String headlineLower = (profileHeadline != null ? profileHeadline : "").toLowerCase(Locale.ROOT);
        double atsFactor = Math.max(0.0, Math.min(1.0, snapshot.atsScore() / 100.0));

        List<RankedRoleTarget> scored = new ArrayList<>();
        for (RoleDefinition role : CareerRoleCatalog.ROLES) {
            List<String> matchedCore = new ArrayList<>();
            List<String> missingCore = new ArrayList<>();
            for (String core : role.coreSkills()) {
                if (hasSkill(core, candidateTokens, rawLower)) {
                    matchedCore.add(formatSkillName(core));
                } else {
                    missingCore.add(formatSkillName(core));
                }
            }

            int supportingMatched = 0;
            for (String sup : role.supportingSkills()) {
                if (hasSkill(sup, candidateTokens, rawLower)) {
                    supportingMatched++;
                }
            }

            double coreRatio = role.coreSkills().isEmpty() ? 0.0 : (double) matchedCore.size() / role.coreSkills().size();
            double supRatio = role.supportingSkills().isEmpty() ? 0.0 : (double) supportingMatched / role.supportingSkills().size();
            double titleBoost = computeTitleAlignment(role.title(), explicitRoleLower, headlineLower, rawLower);

            // Weighted Matrix Score (0..100)
            double rawScore = (coreRatio * 50.0) + (supRatio * 20.0) + (titleBoost * 15.0) + (atsFactor * 15.0);
            int matchPct = (int) Math.max(25, Math.min(98, Math.round(rawScore)));

            RoleMarketProfile market = CareerTargetMarketMatrix.resolve(role.title(), role.domain());
            String personalizedSummary = buildPersonalizedSummary(market, matchedCore);
            List<SignalPill> signals = buildInternationalSignals(market);

            scored.add(new RankedRoleTarget(
                role.title(),
                role.domainLabel(),
                matchPct,
                matchedCore.size(),
                role.coreSkills().size(),
                market.salaryLabel(),
                market.demandLevel(),
                market.competitionLevel(),
                market.growthRate(),
                personalizedSummary,
                matchedCore,
                missingCore,
                signals,
                market.topStates()
            ));
        }

        scored.sort((a, b) -> {
            int cmp = Integer.compare(b.matchPercentage(), a.matchPercentage());
            if (cmp != 0) return cmp;
            return Integer.compare(b.coreMatchedCount(), a.coreMatchedCount());
        });

        return scored.stream().limit(Math.max(1, limit)).toList();
    }

    private static Set<String> collectCandidateTokens(CompletedAnalysisSnapshot snapshot) {
        Set<String> tokens = new HashSet<>();
        if (snapshot.keywords() != null) {
            snapshot.keywords().forEach(k -> tokens.add(k.toLowerCase(Locale.ROOT).strip()));
        }
        return tokens;
    }

    private static boolean hasSkill(String skill, Set<String> tokens, String rawLower) {
        String s = skill.toLowerCase(Locale.ROOT);
        if (tokens.contains(s)) return true;
        if (rawLower.contains(s)) return true;
        if ("ci/cd".equals(s) && (rawLower.contains("cicd") || rawLower.contains("ci-cd") || rawLower.contains("github actions") || rawLower.contains("jenkins"))) {
            return true;
        }
        if ("kubernetes".equals(s) && (rawLower.contains("k8s") || rawLower.contains("k3s") || rawLower.contains("eks"))) {
            return true;
        }
        return false;
    }

    private static double computeTitleAlignment(String roleTitle, String explicitRole, String headline, String rawLower) {
        String rl = roleTitle.toLowerCase(Locale.ROOT);
        if (explicitRole.contains(rl) || rl.contains(explicitRole) && !explicitRole.isBlank()) return 1.0;
        if (headline.contains(rl) || rl.contains(headline) && !headline.isBlank()) return 0.9;
        int hits = 0;
        String[] words = rl.split("[\\s/]+");
        for (String w : words) {
            if (w.length() >= 3 && rawLower.contains(w)) hits++;
        }
        return words.length == 0 ? 0.0 : Math.min(0.85, (double) hits / words.length);
    }

    private static String buildPersonalizedSummary(RoleMarketProfile market, List<String> matchedCore) {
        if (matchedCore.isEmpty()) {
            return market.summary();
        }
        List<String> top = matchedCore.subList(0, Math.min(2, matchedCore.size()));
        return market.summary() + " Strong fit for your " + String.join(" + ", top) + " foundation.";
    }

    private static List<SignalPill> buildInternationalSignals(RoleMarketProfile market) {
        List<SignalPill> pills = new ArrayList<>();
        if (market.optFriendly()) {
            pills.add(new SignalPill("OPT Friendly", "green"));
        }
        pills.add(new SignalPill(
            "High".equalsIgnoreCase(market.h1bSponsorship()) ? "H1B Sponsorship Likely" : "H1B Sponsorship Moderate",
            "blue"
        ));
        pills.add(new SignalPill(market.demandLevel() + " Demand Role", "amber"));
        pills.add(new SignalPill(
            market.competitionLevel() + " Competition",
            "High".equalsIgnoreCase(market.competitionLevel()) ? "red" : "amber"
        ));
        return pills;
    }

    private static String formatSkillName(String raw) {
        return switch (raw.toLowerCase(Locale.ROOT)) {
            case "aws" -> "AWS";
            case "gcp" -> "GCP";
            case "iam" -> "IAM";
            case "ci/cd" -> "CI/CD";
            case "sql" -> "SQL";
            case "sre" -> "SRE";
            case "vpc" -> "VPC";
            case "dns" -> "DNS";
            case "llm" -> "LLM";
            case "rag" -> "RAG";
            case "nlp" -> "NLP";
            case "etl" -> "ETL";
            case "rest api" -> "REST API";
            default -> Character.toUpperCase(raw.charAt(0)) + raw.substring(1);
        };
    }
}
