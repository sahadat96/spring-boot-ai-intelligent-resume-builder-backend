package com.opticareer.app.modules.coverletter.domain;

import com.opticareer.app.modules.resume.domain.ResumeContent;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Deterministic sanitization, company-field extraction, title formatting, bullet-to-prose
 * conversion, and grammar/punctuation cleanup for Cover Letter content.
 */
public final class CoverLetterTextSanitizer {

    private CoverLetterTextSanitizer() {}

    public static final int MAX_TITLE_LENGTH = 60;
    private static final int MAX_COMPANY_NAME_LENGTH = 72;
    private static final int MAX_COMPANY_ADDRESS_LENGTH = 160;

    private static final Pattern LABEL_PREFIX_PATTERN = Pattern.compile(
        "(?i)^(?:the\\s+company|about\\s+the\\s+company|about\\s+us|about|company\\s+overview|"
            + "company\\s+description|company\\s+details|company\\s+profile|company|organization|"
            + "employer|who\\s+we\\s+are|address|location|headquarters)\\s*[:\\-]\\s*"
    );

    private static final Pattern PROSE_COMPANY_EXTRACT_PATTERN = Pattern.compile(
        "^([A-Z0-9][A-Za-z0-9&.'\\-]*(?:,?\\s+[A-Za-z0-9&.'\\-]+){0,5})"
            + "(?:\\s*\\([^)]{1,20}\\))?"
            + "\\s+(?:is|are|was|were|has|have|builds|build|provides|provide|creates|create|"
            + "develops|develop|offers|offer|specializes|focuses|operates|designs|leads|"
            + "delivers|empowers|serves|combines|helps|pioneers|transforms|revolutionizes|"
            + "headquartered|based|founded|located|dedicated|committed)\\b",
        Pattern.CASE_INSENSITIVE
    );

    private static final Pattern PROSE_INDICATOR_PATTERN = Pattern.compile(
        "(?i)\\b(?:is\\s+(?:a|an|the)|are\\s+(?:a|an|the)|was\\s+founded|has\\s+been|"
            + "specializes?\\s+in|focus(?:es)?\\s+on|based\\s+in|headquartered\\s+in|"
            + "we\\s+are|our\\s+(?:company|mission|team|vision|platform|customers)|"
            + "global\\s+shared|leading\\s+provider|fastest[- ]growing|fortune\\s+\\d+|"
            + "builds?|provides?|develops?|offers?|operates?|empowers?|serves?|delivers?|"
            + "transforms?|revolutionizes?|pioneers?)\\b"
    );

    private static final Pattern FUNDING_NOISE_PATTERN = Pattern.compile(
        "(?i)^(?:series\\s+[a-z0-9]+|seed|pre-?seed|public|private|startup|fortune\\s+\\d+|"
            + "\\d+\\+?\\s+employees|founded\\s+(?:in\\s+)?\\d{4}|http\\S+)$"
    );

    private static final Pattern ADDRESS_HINT_PATTERN = Pattern.compile(
        "(?i)(?:\\b[A-Za-z .'-]+,\\s*[A-Z]{2}(?:\\s+\\d{5}(?:-\\d{4})?)?\\b"
            + "|\\b\\d{2,5}\\s+[A-Za-z0-9.'\\-]+\\s+(?:st|street|ave|avenue|blvd|boulevard|rd|road|dr|drive|ln|lane|way|pkwy|parkway|ct|court|plaza|sq|square|suite|ste|floor|fl)\\b"
            + "|\\bremote\\b|\\bhybrid\\b|\\bunited\\s+states\\b|\\busa\\b|\\bcanada\\b|\\buk\\b|\\bgermany\\b|\\bbangladesh\\b)"
    );

    private static final Set<String> LEGAL_SUFFIXES = Set.of(
        "inc", "inc.", "llc", "llc.", "l.l.c.", "ltd", "ltd.", "corp", "corp.", "corporation",
        "co", "co.", "company", "plc", "lp", "l.p.", "llp", "l.l.p.", "gmbh", "s.a.", "b.v.", "pbc"
    );

    private static final String BULLET_CHARS = "\u2022\u2981\u25CF\u25CB\u25E6\u25AA\u25AB\u25A0\u25A1\u2610\u2611\u2612\u2713\u2714\u25B8\u25B9\u25BA\u25BB\u2023\u2043\u2219\u00B7\u25C6\u25C7\u2756\u27A2\u27A4\uFFFD";

    private static final Pattern LEADING_BULLET_PATTERN = Pattern.compile(
        "^[\\s" + BULLET_CHARS + "\\-\\*+\\u2013\\u2014]+|^\\s*(?:\\d{1,2}[.)]|o(?=\\s+[A-Z]))\\s+"
    );

    private static final Pattern INLINE_BULLET_PATTERN = Pattern.compile(
        "[" + BULLET_CHARS + "]+"
    );

    private static final Pattern TRAILING_DANGLING_PATTERN = Pattern.compile(
        "(?i)(?:[,;:\\-/]+|\\s+(?:and|or|but|with|to|for|of|in|on|by|at|as|from|into|including|such\\s+as|via|through|while|that|which|the|a|an))+$"
    );

    private static final Pattern INLINE_COMPANY_PREFIX_BLURB = Pattern.compile(
        "(?i)\\b(?:the\\s+company|about\\s+the\\s+company|about\\s+us|company\\s+overview|company\\s+description)\\s*:\\s*[^\\n.!?]+(?:[.!?]+\\s*[^\\n.!?]+){0,3}"
    );

    private static final Pattern AI_PREAMBLE_LINE = Pattern.compile(
        "(?i)^(?:sure|certainly|here\\s+is|below\\s+is|cover\\s+letter\\s*:|subject\\s*:|re\\s*:).*$"
    );

    private static final Pattern SALUTATION_ECHO_LINE = Pattern.compile(
        "(?i)^(?:dear|hello|hi|to\\s+whom\\s+it\\s+may\\s+concern)\\s+.{1,60}[,:]\\s*$"
    );

    private static final Pattern CLOSING_ECHO_LINE = Pattern.compile(
        "(?i)^(?:sincerely|best\\s+regards|warm\\s+regards|kind\\s+regards|regards|respectfully|yours\\s+truly|thank\\s+you)[,.]?\\s*$"
    );

    private static final Set<String> LOWERCASE_AFTER_I_VERBS = Set.of(
        "directed", "led", "built", "managed", "designed", "developed", "implemented", "automated",
        "created", "deployed", "optimized", "improved", "reduced", "increased", "maintained",
        "supported", "architected", "engineered", "configured", "migrated", "streamlined",
        "delivered", "coordinated", "established", "operated", "monitored", "spearheaded",
        "collaborated", "partnered", "analyzed", "resolved", "troubleshooted", "administered",
        "mentored", "trained", "executed", "launched", "owned", "oversaw", "scaled", "consolidated",
        "integrated", "secured", "standardized", "accelerated", "authored", "championed",
        "containerized", "debugged", "documented", "drove", "enhanced", "evaluated", "facilitated",
        "formulated", "generated", "guided", "handled", "helped", "identified", "initiated",
        "installed", "introduced", "modernized", "orchestrated", "organized", "overhauled",
        "performed", "piloted", "planned", "prepared", "produced", "provided", "published",
        "rebuilt", "redesigned", "refactored", "released", "replaced", "reported", "researched",
        "revamped", "reviewed", "saved", "scheduled", "scripted", "simplified", "solved",
        "strengthened", "supervised", "tested", "tracked", "transformed", "upgraded", "utilized",
        "validated", "worked", "wrote"
    );

    private static final Pattern I_CAP_VERB_PATTERN = Pattern.compile("\\bI\\s+([A-Z][a-z]{2,})\\b");
    private static final Pattern DANGLING_BEFORE_PERIOD = Pattern.compile(
        "(?i)(?:,\\s*(?:and|or|but|with|to|for|of|in|on|by|as|including|such\\s+as|via)|\\s+(?:and|or|but|with|to|for|of|including))\\s*\\."
    );
    private static final Pattern MISSING_SPACE_AFTER_PERIOD = Pattern.compile(
        "(?<=[a-z0-9)\\]])([.!?])([A-Z][a-z])"
    );
    private static final Pattern DUPLICATE_WORD_PATTERN = Pattern.compile(
        "(?i)\\b(the|a|an|and|or|to|for|in|of|at|with|on|by|my|our|your|is|was|have|that|this|as)\\s+\\1\\b"
    );

    private static final Set<String> KEEP_UPPER_WORDS = Set.of(
        "I", "AWS", "GCP", "OCI", "IBM", "SAP", "API", "APIs", "CI/CD", "SQL", "NoSQL", "REST",
        "HTTP", "HTTPS", "DNS", "VPN", "SSH", "SSL", "TLS", "IAM", "VPC", "EC2", "S3", "EKS",
        "ECS", "RDS", "ALB", "ELB", "CDN", "CLI", "SDK", "JVM", "JDK", "XML", "JSON", "YAML",
        "HTML", "CSS", "PHP", "ETL", "KPI", "KPIs", "SLA", "SLAs", "SLO", "SLOs", "SRE", "SOC",
        "SOC2", "HIPAA", "GDPR", "OWASP", "RBAC", "SSO", "LDAP", "AD", "OS", "VM", "VMs", "UI",
        "UX", "QA", "IT", "HR", "US", "USA", "UK", "EU", "NY", "CA", "TX", "WA", "FL", "NJ", "IL",
        "RHCSA", "RHCE", "CCNA", "CKA", "CKAD", "PMP", "TCP/IP", "K8s", "K3s", "IaC"
    );

    /**
     * Resolves a concise, clean company name from explicit {@code companyName} or raw {@code companyDetails}.
     * Never returns a multi-sentence blurb or {@code "The Company: ..."} prefix.
     */
    public static String cleanCompanyName(String rawCompanyName, String rawCompanyDetails) {
        String explicit = extractSingleCompanyName(rawCompanyName);
        if (!explicit.isBlank()) {
            return explicit;
        }
        return extractSingleCompanyName(rawCompanyDetails);
    }

    private static String extractSingleCompanyName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String text = raw.replace("\r\n", "\n")
            .replaceAll("[\\u200B-\\u200D\\uFEFF]", "")
            .replace("**", "")
            .replace("__", "")
            .strip();
        if (text.isBlank()) {
            return "";
        }

        // First non-blank line if multi-line
        String candidate = text;
        if (candidate.contains("\n")) {
            for (String line : candidate.split("\\R")) {
                String l = stripLabelPrefix(stripBulletArtifacts(line));
                if (!l.isBlank()) {
                    candidate = l;
                    break;
                }
            }
        } else {
            candidate = stripLabelPrefix(stripBulletArtifacts(candidate));
        }

        // Repeatedly strip nested labels like "Company: About Us: Acme"
        candidate = stripLabelPrefix(candidate);

        // Split on middot or pipe metadata separators (e.g. "CloudCore · Series C · Austin, TX")
        if (candidate.contains("·")) {
            candidate = candidate.split("·")[0].strip();
        } else if (candidate.contains("|")) {
            candidate = candidate.split("\\|")[0].strip();
        }

        // If prose description (e.g. "Faraday Future (FFAI) is a California-based..."), extract name before verb
        Matcher proseMatch = PROSE_COMPANY_EXTRACT_PATTERN.matcher(candidate);
        if (proseMatch.find()) {
            String extracted = cleanCompanySuffix(proseMatch.group(1).strip());
            if (isSafeCompanyName(extracted)) {
                return extracted;
            }
        }

        // Handle em-dash / en-dash separators (e.g. "Acme Corp — Careers" or "CloudCore – Remote")
        if (candidate.contains(" — ") || candidate.contains(" – ") || candidate.contains(" - ")) {
            String left = candidate.split("\\s+[\\u2014\\u2013\\-]\\s+", 2)[0].strip();
            if (!left.isBlank() && isSafeCompanyName(left)) {
                candidate = left;
            }
        }

        // Handle structured comma format ("ABC Technologies, Los Angeles, CA" or "Acme, Inc., Austin, TX")
        if (candidate.contains(",")) {
            String[] parts = candidate.split(",");
            String first = parts[0].strip();
            if (parts.length >= 2) {
                String secondToken = parts[1].strip().toLowerCase(Locale.ROOT).replaceAll("[\\s.]+$", "");
                if (LEGAL_SUFFIXES.contains(parts[1].strip().toLowerCase(Locale.ROOT))
                    || LEGAL_SUFFIXES.contains(secondToken)) {
                    candidate = first + ", " + parts[1].strip();
                } else {
                    candidate = first;
                }
            } else {
                candidate = first;
            }
        }

        // Strip trailing sentence punctuation/ticker parenthetical when prose followed
        candidate = cleanCompanySuffix(candidate);

        // Final safety guard: never return a multi-sentence blurb or prose fragment
        if (!isSafeCompanyName(candidate)) {
            return "";
        }
        return candidate;
    }

    /**
     * Resolves a clean company address block line(s). Never copies raw multi-sentence descriptions.
     */
    public static String cleanCompanyAddress(String rawCompanyAddress, String rawCompanyDetails, String resolvedCompanyName) {
        if (rawCompanyAddress != null && !rawCompanyAddress.isBlank()) {
            String cleaned = sanitizeExplicitAddress(rawCompanyAddress);
            if (!cleaned.isBlank()) {
                return cleaned;
            }
        }
        if (rawCompanyDetails == null || rawCompanyDetails.isBlank()) {
            return "";
        }

        String normalizedRaw = rawCompanyDetails.replace("\r\n", "\n").strip();
        // Do not pull address prose out of multi-sentence blurbs
        if (isProseDescription(normalizedRaw)) {
            return "";
        }

        if (normalizedRaw.contains("\n")) {
            List<String> addrLines = new ArrayList<>();
            String[] lines = normalizedRaw.split("\\R");
            for (int i = 0; i < lines.length; i++) {
                String l = stripLabelPrefix(stripBulletArtifacts(lines[i]));
                if (l.isBlank() || isProseDescription(l) || FUNDING_NOISE_PATTERN.matcher(l).matches()) {
                    continue;
                }
                if (i == 0 && !resolvedCompanyName.isBlank()
                    && l.equalsIgnoreCase(resolvedCompanyName)) {
                    continue;
                }
                if (!resolvedCompanyName.isBlank() && addrLines.isEmpty()
                    && l.toLowerCase(Locale.ROOT).startsWith(resolvedCompanyName.toLowerCase(Locale.ROOT))) {
                    String rem = l.substring(resolvedCompanyName.length()).replaceFirst("^[,;\\s·|—–-]+", "").strip();
                    if (!rem.isBlank() && !isProseDescription(rem) && !FUNDING_NOISE_PATTERN.matcher(rem).matches()) {
                        addrLines.add(rem);
                    }
                    continue;
                }
                addrLines.add(l);
            }
            String joined = String.join("\n", addrLines).strip();
            return joined.length() <= MAX_COMPANY_ADDRESS_LENGTH ? joined : "";
        }

        if (normalizedRaw.contains("·")) {
            String[] parts = normalizedRaw.split("·");
            List<String> addrParts = new ArrayList<>();
            for (int i = 1; i < parts.length; i++) {
                String p = stripLabelPrefix(parts[i].strip());
                if (p.isBlank() || isProseDescription(p) || FUNDING_NOISE_PATTERN.matcher(p).matches()) {
                    continue;
                }
                if (ADDRESS_HINT_PATTERN.matcher(p).find()) {
                    addrParts.add(p);
                }
            }
            String joined = String.join(", ", addrParts).strip();
            return joined.length() <= MAX_COMPANY_ADDRESS_LENGTH ? joined : "";
        }

        String stripped = stripLabelPrefix(normalizedRaw);
        if (!resolvedCompanyName.isBlank() && stripped.toLowerCase(Locale.ROOT).startsWith(resolvedCompanyName.toLowerCase(Locale.ROOT))) {
            String rest = stripped.substring(resolvedCompanyName.length()).strip();
            if (rest.startsWith(",") || rest.startsWith("|") || rest.startsWith("—") || rest.startsWith("–") || rest.startsWith("-")) {
                rest = rest.replaceFirst("^[,|—–\\-]+\\s*", "").strip();
                if (!rest.isBlank() && !isProseDescription(rest) && !FUNDING_NOISE_PATTERN.matcher(rest).matches()
                    && rest.length() <= MAX_COMPANY_ADDRESS_LENGTH) {
                    return rest;
                }
            }
        }
        return "";
    }

    /**
     * Produces a clean, safe {@code companyDetails} value containing no {@code "The Company:"} prefixes
     * and no raw multi-sentence descriptions.
     */
    public static String cleanCompanyDetails(String resolvedCompanyName, String resolvedCompanyAddress, String rawCompanyDetails) {
        String name = resolvedCompanyName == null ? "" : resolvedCompanyName.strip();
        String addr = resolvedCompanyAddress == null ? "" : resolvedCompanyAddress.strip();

        if (!name.isBlank() && !addr.isBlank()) {
            return addr.contains("\n") ? name + "\n" + addr : name + ", " + addr;
        }
        if (!name.isBlank()) {
            return name;
        }
        if (!addr.isBlank()) {
            return addr;
        }
        if (rawCompanyDetails == null || rawCompanyDetails.isBlank()) {
            return "";
        }
        String candidate = stripLabelPrefix(stripBulletArtifacts(rawCompanyDetails));
        if (isProseDescription(candidate) || candidate.length() > MAX_COMPANY_ADDRESS_LENGTH) {
            return "";
        }
        return candidate;
    }

    public static boolean isProseDescription(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String t = text.strip();
        if (LABEL_PREFIX_PATTERN.matcher(t).find()) {
            return true;
        }
        if (PROSE_INDICATOR_PATTERN.matcher(t).find() && t.split("\\s+").length >= 5) {
            return true;
        }
        // Multiple sentences (period followed by space and capital letter, excluding abbreviations, legal suffixes & street directionals like "S. Figueroa")
        String withoutLegal = t
            .replaceAll("(?i)\\b(?:inc|llc|ltd|corp|co|st|ave|blvd|rd|dr|ln|ct|pkwy|pl|sq|ste|fl|apt|bldg|no|dept|mr|mrs|ms|jr|sr|ph\\.d|u\\.s|n\\.e|n\\.w|s\\.e|s\\.w)\\.", "")
            .replaceAll("\\b[A-Za-z]\\.", "");
        if (Pattern.compile("\\.\\s+[A-Z]").matcher(withoutLegal).find()) {
            return true;
        }
        return t.length() > 140 || t.split("\\s+").length > 18;
    }

    public static String cleanRoleTitle(String targetRole, String jobDescription, ResumeContent resume) {
        String candidate = cleanSingleRole(targetRole);
        if (!candidate.isBlank()) {
            return candidate;
        }
        if (resume != null && resume.contact() != null) {
            candidate = cleanSingleRole(resume.contact().targetRoleTitle());
            if (!candidate.isBlank()) {
                return candidate;
            }
        }
        if (resume != null && resume.careerTarget() != null) {
            candidate = cleanSingleRole(resume.careerTarget().targetRole());
            if (!candidate.isBlank()) {
                return candidate;
            }
        }
        if (jobDescription != null && !jobDescription.isBlank()) {
            for (String line : jobDescription.strip().split("\\R")) {
                String l = stripBulletArtifacts(line).replaceFirst("(?i)^(?:job\\s+title|position|role)\\s*[:\\-]\\s*", "").strip();
                if (l.isBlank() || LABEL_PREFIX_PATTERN.matcher(l).find() || isProseDescription(l)) {
                    continue;
                }
                int atIdx = l.toLowerCase(Locale.ROOT).indexOf(" at ");
                if (atIdx > 2 && atIdx < 60) {
                    l = l.substring(0, atIdx).strip();
                }
                if (l.contains(" — ")) l = l.split(" — ", 2)[0].strip();
                if (l.contains(" – ")) l = l.split(" – ", 2)[0].strip();
                if (l.contains(" | ")) l = l.split(" \\| ", 2)[0].strip();
                if (l.length() >= 3 && l.length() <= 60 && !l.endsWith(":")) {
                    return l;
                }
                break;
            }
        }
        return "";
    }

    private static String cleanSingleRole(String raw) {
        if (raw == null || raw.isBlank()) return "";
        String r = stripBulletArtifacts(raw).strip();
        r = r.replaceFirst("(?i)^(?:job\\s+title|position|role)\\s*[:\\-]\\s*", "").strip();
        if (r.contains(" | ")) r = r.split(" \\| ", 2)[0].strip();
        if (r.contains(" — ")) r = r.split(" — ", 2)[0].strip();
        if (r.contains(" – ")) r = r.split(" – ", 2)[0].strip();
        int atIdx = r.toLowerCase(Locale.ROOT).indexOf(" at ");
        if (atIdx > 2 && atIdx < 65) {
            r = r.substring(0, atIdx).strip();
        }
        r = r.replaceAll("[,;:.]+$", "").strip();
        if (isProseDescription(r) || r.length() > 80) {
            return truncateAtWord(r, 55);
        }
        return r;
    }

    /**
     * Derives a concise cover letter title such as {@code "DevOps Engineer — CloudCore"},
     * capped at {@value #MAX_TITLE_LENGTH} characters.
     */
    public static String deriveConciseTitle(String targetRole, String companyName, String fallback) {
        String role = cleanSingleRole(targetRole);
        String company = extractSingleCompanyName(companyName);
        String rawTitle;
        if (!role.isBlank() && !company.isBlank()) {
            rawTitle = role + " \u2014 " + company;
        } else if (!role.isBlank()) {
            rawTitle = role + " Cover Letter";
        } else if (!company.isBlank()) {
            rawTitle = company + " Cover Letter";
        } else {
            String cleanFallback = stripLabelPrefix(stripBulletArtifacts(fallback == null ? "" : fallback));
            rawTitle = cleanFallback.isBlank() || isProseDescription(cleanFallback) ? "Cover Letter" : cleanFallback;
        }
        return truncateAtWord(rawTitle, MAX_TITLE_LENGTH);
    }

    /**
     * Sanitizes a user- or client-provided title if it accidentally embeds a prose company blurb.
     */
    public static String sanitizeProvidedTitle(String providedTitle, String targetRole, String companyName, String fallback) {
        if (providedTitle == null || providedTitle.isBlank()) {
            return deriveConciseTitle(targetRole, companyName, fallback);
        }
        String t = stripBulletArtifacts(providedTitle).strip();
        if (LABEL_PREFIX_PATTERN.matcher(t).find() || isProseDescription(t) || t.length() > 85) {
            return deriveConciseTitle(targetRole, companyName, fallback);
        }
        return truncateAtWord(t, MAX_TITLE_LENGTH);
    }

    /**
     * Converts a raw resume bullet into a clean prose clause safe to embed inside a sentence.
     * Strips bullet characters ({@code •}, {@code ⦁}, {@code □}, etc.), fixes line-wrap hyphens,
     * removes trailing dangling conjunctions/prepositions ({@code ", and."}), and lowercases the
     * leading action verb while preserving acronyms.
     */
    public static String bulletToClause(String rawBullet) {
        if (rawBullet == null || rawBullet.isBlank()) {
            return "";
        }
        String s = rawBullet
            .replace("\r\n", " ")
            .replace("\n", " ")
            .replace("\r", " ")
            .replace('\u00A0', ' ')
            .replaceAll("[\\u200B-\\u200D\\uFEFF\\uE000-\\uF8FF]", "");
        // Fix broken hyphenation from PDF wrapping (e.g. "infra- structure" -> "infrastructure")
        s = s.replaceAll("([a-z]{2,})-\\s+([a-z]{2,})", "$1$2");
        s = stripBulletArtifacts(s);
        // Remove leading pronoun if bullet already started with "I "
        s = s.replaceFirst("^(?:I|We)\\s+", "").strip();
        // Strip leading "responsible for" / "tasked with" awkwardness isn't mandatory; normalize whitespace
        s = s.replaceAll("\\s{2,}", " ").strip();
        // Remove dangling conjunctions / prepositions / punctuation at end repeatedly
        String prev;
        do {
            prev = s;
            s = TRAILING_DANGLING_PATTERN.matcher(s).replaceAll("").strip();
        } while (!s.equals(prev));

        // Guard against unbalanced opening parenthesis left by truncation
        long opens = s.chars().filter(ch -> ch == '(').count();
        long closes = s.chars().filter(ch -> ch == ')').count();
        if (opens > closes) {
            int lastOpen = s.lastIndexOf('(');
            if (lastOpen > 15) {
                s = TRAILING_DANGLING_PATTERN.matcher(s.substring(0, lastOpen)).replaceAll("").strip();
            }
        }

        if (s.split("\\s+").length < 4) {
            return "";
        }
        return lowercaseLeadingVerb(s);
    }

    /**
     * Strips leading/inline bullet glyphs, checkboxes, zero-width chars, and PDF replacement chars.
     */
    public static String stripBulletArtifacts(String raw) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        String s = raw
            .replaceAll("[\\u200B-\\u200D\\uFEFF\\uE000-\\uF8FF]", "")
            .replace('\u00A0', ' ')
            .replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]", "");
        s = LEADING_BULLET_PATTERN.matcher(s).replaceAll("");
        s = INLINE_BULLET_PATTERN.matcher(s).replaceAll(" ");
        return s.replaceAll("[ \\t]{2,}", " ").strip();
    }

    /**
     * Full post-processing cleanup pass for generated/improved cover letter prose.
     * Removes bullet artifacts, leaked {@code "The Company: ..."} blurbs, stray single line breaks,
     * duplicate words/sentences, AI preambles, echoed salutations/closings, and broken punctuation.
     */
    public static String cleanProseBody(String rawBody, String rawCompanyDetails, String cleanCompanyName) {
        if (rawBody == null || rawBody.isBlank()) {
            return "";
        }
        String employerFallback = (cleanCompanyName != null && !cleanCompanyName.isBlank())
            ? cleanCompanyName.strip()
            : "your organization";

        String body = rawBody
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace('\u00A0', ' ')
            .replaceAll("[\\u200B-\\u200D\\uFEFF\\uE000-\\uF8FF]", "")
            .replaceAll("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]", "")
            .replace("**", "")
            .replace("__", "")
            .strip();

        // Remove raw company blurb if it leaked verbatim into the body
        if (rawCompanyDetails != null && !rawCompanyDetails.isBlank()) {
            String rawTrim = rawCompanyDetails.replace("\r\n", " ").replace('\n', ' ').replaceAll("\\s{2,}", " ").strip();
            String withoutLabel = stripLabelPrefix(rawTrim);
            if (rawTrim.length() >= 45 && isProseDescription(rawTrim)) {
                body = replaceCaseInsensitive(body, rawTrim, employerFallback);
            }
            if (withoutLabel.length() >= 45 && isProseDescription(withoutLabel)) {
                body = replaceCaseInsensitive(body, withoutLabel, employerFallback);
            }
            // Also catch truncated first 70+ chars of the blurb
            if (withoutLabel.length() >= 70 && isProseDescription(withoutLabel)) {
                String snippet = withoutLabel.substring(0, 65).strip();
                body = body.replaceAll("(?i)" + Pattern.quote(snippet) + "[^.\\n]*\\.?", employerFallback);
            }
        }
        // Catch any remaining "The Company: ..." prose blurb pattern
        body = INLINE_COMPANY_PREFIX_BLURB.matcher(body).replaceAll(Matcher.quoteReplacement(employerFallback));

        // Split paragraphs on blank lines; inside each paragraph unwrap stray line breaks & fix hyphenation
        String[] rawParagraphs = body.split("\\n\\s*\\n");
        List<String> cleanedParagraphs = new ArrayList<>();
        Set<String> seenSentences = new HashSet<>();

        for (String rawPara : rawParagraphs) {
            List<String> lines = Arrays.stream(rawPara.split("\\n"))
                .map(String::strip)
                .filter(l -> !l.isBlank())
                .toList();
            if (lines.isEmpty()) continue;

            // Drop AI preamble lines or echoed salutation/closing lines
            List<String> proseLines = new ArrayList<>();
            for (int i = 0; i < lines.size(); i++) {
                String l = stripBulletArtifacts(lines.get(i));
                if (l.isBlank()) continue;
                if (cleanedParagraphs.isEmpty() && i == 0 && AI_PREAMBLE_LINE.matcher(l).matches()) continue;
                if (cleanedParagraphs.isEmpty() && SALUTATION_ECHO_LINE.matcher(l).matches()) continue;
                if (CLOSING_ECHO_LINE.matcher(l).matches()) continue;
                proseLines.add(l);
            }
            if (proseLines.isEmpty()) continue;

            String joined = String.join(" ", proseLines);
            // Fix hyphenated line-wraps
            joined = joined.replaceAll("([a-z]{2,})-\\s+([a-z]{2,})", "$1$2");
            joined = cleanSingleParagraphPunctuation(joined);
            joined = deduplicateSentences(joined, seenSentences);
            joined = cleanSingleParagraphPunctuation(joined);

            if (!joined.isBlank()) {
                // Capitalize first letter
                if (Character.isLowerCase(joined.charAt(0))) {
                    joined = Character.toUpperCase(joined.charAt(0)) + joined.substring(1);
                }
                // Ensure paragraph ends cleanly with sentence punctuation
                char last = joined.charAt(joined.length() - 1);
                if (last != '.' && last != '!' && last != '?') {
                    joined = joined.replaceAll("[,;:\\-]+$", "").strip() + ".";
                }
                cleanedParagraphs.add(joined);
            }
        }

        // Keep prose crisp in 3-4 paragraphs if AI emitted a stray tiny 5th+ paragraph
        while (cleanedParagraphs.size() > 4) {
            int lastIdx = cleanedParagraphs.size() - 1;
            int prevIdx = lastIdx - 1;
            if (countWords(cleanedParagraphs.get(lastIdx)) < 35) {
                cleanedParagraphs.set(prevIdx, cleanedParagraphs.get(prevIdx) + " " + cleanedParagraphs.get(lastIdx));
                cleanedParagraphs.remove(lastIdx);
            } else {
                // Merge two shortest adjacent middle paragraphs
                int mergeIdx = 1;
                int minCombined = Integer.MAX_VALUE;
                for (int i = 0; i < cleanedParagraphs.size() - 1; i++) {
                    int combined = countWords(cleanedParagraphs.get(i)) + countWords(cleanedParagraphs.get(i + 1));
                    if (combined < minCombined) {
                        minCombined = combined;
                        mergeIdx = i;
                    }
                }
                cleanedParagraphs.set(mergeIdx, cleanedParagraphs.get(mergeIdx) + " " + cleanedParagraphs.get(mergeIdx + 1));
                cleanedParagraphs.remove(mergeIdx + 1);
            }
        }

        return String.join("\n\n", cleanedParagraphs);
    }

    public static String cleanSalutation(String rawSalutation, String recipient) {
        String cleanRec = (recipient == null || recipient.isBlank()) ? "Hiring Manager" : stripBulletArtifacts(recipient).strip();
        if (isProseDescription(cleanRec) || cleanRec.length() > 80) {
            cleanRec = "Hiring Manager";
        }
        String s = rawSalutation == null ? "" : stripBulletArtifacts(rawSalutation).strip();
        if (s.isBlank()
            || s.toLowerCase(Locale.ROOT).contains("whom it may concern")
            || LABEL_PREFIX_PATTERN.matcher(s).find()
            || isProseDescription(s)) {
            return "Dear " + cleanRec + ",";
        }
        s = s.replaceAll("[,;:]+$", "").strip();
        return s + ",";
    }

    public static String cleanClosing(String rawClosing) {
        String c = rawClosing == null ? "" : stripBulletArtifacts(rawClosing).strip();
        if (c.isBlank() || isProseDescription(c) || c.length() > 40) {
            return "Sincerely,";
        }
        c = c.replaceAll("[,;:.]+$", "").strip();
        return c + ",";
    }

    public static String cleanRecipient(String rawRecipient) {
        if (rawRecipient == null || rawRecipient.isBlank()) {
            return "Hiring Manager";
        }
        String r = stripLabelPrefix(stripBulletArtifacts(rawRecipient)).strip();
        if (r.isBlank() || isProseDescription(r) || r.length() > 80) {
            return "Hiring Manager";
        }
        return r;
    }

    public static int countWords(String text) {
        if (text == null || text.isBlank()) return 0;
        return text.strip().split("\\s+").length;
    }

    public static boolean hasFormattingArtifacts(String body) {
        if (body == null || body.isBlank()) return false;
        if (INLINE_BULLET_PATTERN.matcher(body).find()) return true;
        if (DANGLING_BEFORE_PERIOD.matcher(body).find()) return true;
        if (INLINE_COMPANY_PREFIX_BLURB.matcher(body).find()) return true;
        if (Pattern.compile("(?i)\\b(?:the company|about the company)\\s*:").matcher(body).find()) return true;
        if (body.contains("..")) return true;
        Matcher m = I_CAP_VERB_PATTERN.matcher(body);
        while (m.find()) {
            if (LOWERCASE_AFTER_I_VERBS.contains(m.group(1).toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    public static String truncateAtWord(String text, int maxLen) {
        if (text == null) return "";
        String t = text.replaceAll("\\s{2,}", " ").strip();
        if (t.length() <= maxLen) return t;
        int cut = t.lastIndexOf(' ', maxLen);
        if (cut < maxLen / 2) cut = maxLen;
        return t.substring(0, cut).replaceAll("[\\s,\\u2014\\u2013\\-:;]+$", "").strip();
    }

    private static String cleanSingleParagraphPunctuation(String input) {
        String s = input.strip();
        if (s.isEmpty()) return "";

        // Normalize bullet leftovers and multiple spaces
        s = INLINE_BULLET_PATTERN.matcher(s).replaceAll(" ");
        // Fix standalone lowercase pronoun "i"
        s = s.replaceAll("(?<=^|[\\s(\"])i(?=[\\s',.!?;:)])", "I");
        // Fix "I I " duplicated pronoun
        s = s.replaceAll("\\bI\\s+I\\b", "I");
        // Fix "I Directed ..." -> "I directed ..."
        Matcher verbMatcher = I_CAP_VERB_PATTERN.matcher(s);
        StringBuffer vb = new StringBuffer();
        while (verbMatcher.find()) {
            String verb = verbMatcher.group(1);
            if (LOWERCASE_AFTER_I_VERBS.contains(verb.toLowerCase(Locale.ROOT))) {
                verbMatcher.appendReplacement(vb, "I " + Matcher.quoteReplacement(verb.toLowerCase(Locale.ROOT)));
            } else {
                verbMatcher.appendReplacement(vb, Matcher.quoteReplacement(verbMatcher.group(0)));
            }
        }
        verbMatcher.appendTail(vb);
        s = vb.toString();

        // Fix dangling conjunctions/prepositions before periods (e.g. "clients, and. Additionally,")
        s = DANGLING_BEFORE_PERIOD.matcher(s).replaceAll(".");
        // Fix spaces before punctuation
        s = s.replaceAll("\\s+([,.;:!?])", "$1");
        // Fix broken punctuation combos
        s = s.replaceAll("[,;:]\\s*\\.", ".");
        s = s.replaceAll("\\.\\s*[,;:]", ".");
        s = s.replaceAll("\\.{2,}", ".");
        s = s.replaceAll(",{2,}", ",");
        s = s.replaceAll(";{2,}", ";");
        s = s.replaceAll("\\?{2,}", "?");
        s = s.replaceAll("!{2,}", "!");
        s = s.replaceAll(",\\s*,", ",");
        // Ensure space after sentence boundary punctuation
        s = MISSING_SPACE_AFTER_PERIOD.matcher(s).replaceAll("$1 $2");
        // Ensure space after commas/semicolons before letters (avoid breaking numbers like 1,000)
        s = s.replaceAll("([,;:])([A-Za-z])", "$1 $2");
        // Collapse repeated small words ("the the", "and and")
        s = DUPLICATE_WORD_PATTERN.matcher(s).replaceAll("$1");
        // Collapse whitespace
        s = s.replaceAll("[ \\t]{2,}", " ").strip();
        return s;
    }

    private static String deduplicateSentences(String paragraph, Set<String> seenNormalized) {
        String[] parts = paragraph.split("(?<=[.!?])\\s+(?=[A-Z])");
        if (parts.length <= 1) {
            String key = normalizeSentenceKey(paragraph);
            if (!key.isBlank() && !seenNormalized.add(key)) {
                return "";
            }
            return paragraph;
        }
        List<String> kept = new ArrayList<>();
        for (String part : parts) {
            String trimmed = part.strip();
            if (trimmed.isEmpty()) continue;
            String key = normalizeSentenceKey(trimmed);
            if (key.length() < 15 || seenNormalized.add(key)) {
                kept.add(trimmed);
            }
        }
        return String.join(" ", kept);
    }

    private static String normalizeSentenceKey(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").strip();
    }

    private static String sanitizeExplicitAddress(String raw) {
        String cleaned = raw.replace("\r\n", "\n")
            .replaceAll("[\\u200B-\\u200D\\uFEFF]", "")
            .strip();
        List<String> kept = new ArrayList<>();
        for (String line : cleaned.split("\\R")) {
            String l = stripLabelPrefix(stripBulletArtifacts(line)).strip();
            if (!l.isBlank() && !isProseDescription(l)) {
                kept.add(l);
            }
        }
        String joined = String.join("\n", kept).strip();
        return joined.length() <= MAX_COMPANY_ADDRESS_LENGTH ? joined : "";
    }

    private static String stripLabelPrefix(String s) {
        String current = s == null ? "" : s.strip();
        String prev;
        do {
            prev = current;
            current = LABEL_PREFIX_PATTERN.matcher(current).replaceFirst("").strip();
        } while (!current.equals(prev));
        return current;
    }

    private static String cleanCompanySuffix(String s) {
        String out = s.strip()
            .replaceAll("^[\"'`]+|[\"'`]+$", "")
            .replaceAll("[,;:\\-]+$", "")
            .strip();
        // Strip trailing parenthetical ticker like "Faraday Future (FFAI)" only if nothing follows
        out = out.replaceAll("\\s*\\([A-Z]{2,6}\\)\\s*$", "").strip();
        return out;
    }

    private static boolean isSafeCompanyName(String candidate) {
        if (candidate == null || candidate.isBlank()) return false;
        String c = candidate.strip();
        if (c.length() < 2 || c.length() > MAX_COMPANY_NAME_LENGTH) return false;
        if (c.split("\\s+").length > 8) return false;
        if (LABEL_PREFIX_PATTERN.matcher(c).find()) return false;
        if (PROSE_INDICATOR_PATTERN.matcher(c).find() && c.split("\\s+").length >= 4) return false;
        return !Pattern.compile("\\.\\s+[A-Z]").matcher(c).find();
    }

    private static String lowercaseLeadingVerb(String s) {
        if (s.isEmpty()) return s;
        String firstWord = s.split("[\\s,;:.]+", 2)[0];
        if (KEEP_UPPER_WORDS.contains(firstWord)) {
            return s;
        }
        // Preserve ALL-CAPS acronyms (AWS, CI/CD, API) or camelCase brands (GitHub, PostgreSQL, DevOps, JavaScript)
        if (firstWord.length() >= 2 && firstWord.equals(firstWord.toUpperCase(Locale.ROOT))) {
            return s;
        }
        if (firstWord.length() >= 2 && firstWord.substring(1).chars().anyMatch(Character::isUpperCase)) {
            return s;
        }
        return Character.toLowerCase(s.charAt(0)) + s.substring(1);
    }

    private static String replaceCaseInsensitive(String source, String target, String replacement) {
        return Pattern.compile("(?i)" + Pattern.quote(target))
            .matcher(source)
            .replaceAll(Matcher.quoteReplacement(replacement));
    }
}
