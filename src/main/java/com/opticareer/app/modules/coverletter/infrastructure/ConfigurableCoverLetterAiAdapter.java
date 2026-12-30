package com.opticareer.app.modules.coverletter.infrastructure;

import com.opticareer.app.modules.analysis.application.SubscriptionCheckerPort;
import com.opticareer.app.modules.coverletter.application.CoverLetterAiAssistPort;
import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
import com.opticareer.app.modules.coverletter.domain.CoverLetterGeneratorEngine;
import com.opticareer.app.modules.coverletter.domain.CoverLetterTextSanitizer;
import com.opticareer.app.modules.resume.domain.ResumeContent;
import com.opticareer.app.platform.config.AppProperties;
import com.opticareer.app.platform.crypto.FieldCipher;
import com.opticareer.app.platform.idempotency.IdempotentCommand;
import com.opticareer.app.platform.json.Json;
import com.opticareer.app.shared.id.UuidV7;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.*;
import java.util.concurrent.Semaphore;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * Provider-agnostic AI adapter for high-signal, recruiter-ready Cover Letter generation & rewriting.
 *
 * <p>Prompts strictly require:
 * <ul>
 *   <li>250–350 words in 3–4 crisp paragraphs that fit cleanly on 1 US Letter page.</li>
 *   <li>Employer referenced by concise {@code companyName} ONLY (never raw blurbs or {@code "The Company:"}).</li>
 *   <li>2–3 concrete JD requirements mapped explicitly to verified resume roles, projects, tools, and metrics.</li>
 *   <li>Zero fabricated claims, zero bullet characters, and zero verbatim JD/company-description pasting.</li>
 * </ul>
 * All AI outputs pass through {@link CoverLetterTextSanitizer#cleanProseBody} before returning.
 */
@Component
public class ConfigurableCoverLetterAiAdapter implements CoverLetterAiAssistPort {

    private static final Logger log = LoggerFactory.getLogger(ConfigurableCoverLetterAiAdapter.class);
    private static final String PROMPT_VERSION = "v2";
    private static final int RESERVED_TOKENS = 2200;

    private static final String SYSTEM_PROMPT = """
        You are an executive career strategist and expert cover letter writer.
        Write authentic, crisp, recruiter-ready cover letters tailored to the target role.
        Every factual claim, employer, job title, project, tool, certification, degree, year count, and metric
        MUST come strictly from the provided Verified Candidate Evidence (or original cover letter when rewriting).
        NEVER fabricate or exaggerate experience.
        NEVER paste raw job description sentences, company description blurbs, "The Company:" prefixes, markdown, or bullet symbols.
        Output strict valid JSON only.
        """;

    private final AppProperties.Ai aiConfig;
    private final SubscriptionCheckerPort subscriptionChecker;
    private final CoverLetterGeneratorEngine generatorEngine;
    private final Json json;
    private final FieldCipher cipher;
    private final @Nullable JdbcTemplate jdbc;
    private final HttpClient httpClient;
    private final Semaphore concurrencyGate;

    public ConfigurableCoverLetterAiAdapter(
            AppProperties properties,
            SubscriptionCheckerPort subscriptionChecker,
            CoverLetterGeneratorEngine generatorEngine,
            Json json,
            FieldCipher cipher,
            @Nullable JdbcTemplate jdbc) {
        this.aiConfig = properties.ai();
        this.subscriptionChecker = subscriptionChecker;
        this.generatorEngine = generatorEngine;
        this.json = json;
        this.cipher = cipher;
        this.jdbc = jdbc;
        this.concurrencyGate = new Semaphore(Math.max(1, aiConfig.maxConcurrent()));
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    }

    @Override
    public Optional<GeneratedLetterBody> generateCoverLetterBody(
            UUID ownerId,
            UUID referenceId,
            CoverLetterContent currentContent,
            ResumeContent optionalResume,
            String targetRole,
            String jobDescription,
            String companyName,
            String rawCompanyContext,
            String tone) {
        if (!canInvokeAi(ownerId)) {
            return Optional.empty();
        }
        String cleanCompany = CoverLetterTextSanitizer.cleanCompanyName(
            companyName,
            !isBlank(rawCompanyContext) ? rawCompanyContext : (currentContent != null ? currentContent.companyDetails() : "")
        );
        String employerLabel = !cleanCompany.isBlank() ? cleanCompany : "your organization";
        String cleanRole = CoverLetterTextSanitizer.cleanRoleTitle(targetRole, jobDescription, optionalResume);
        String recipient = CoverLetterTextSanitizer.cleanRecipient(currentContent != null ? currentContent.recipient() : null);

        List<String> jdKeywords = generatorEngine.extractKeywords(jobDescription, 12);
        List<String> priorityReqs = generatorEngine.extractPriorityRequirements(jobDescription, cleanRole, rawCompanyContext, 4);
        String resumeDigest = generatorEngine.buildStructuredResumeDigest(optionalResume, jdKeywords);
        String backgroundHint = buildBackgroundCompanyHint(rawCompanyContext, cleanCompany);

        String prompt = """
            Draft a tailored, recruiter-ready cover letter body using the verified facts below.

            HARD REQUIREMENTS:
            1. Write strictly 3–4 crisp paragraphs totaling 250–350 words (must fit cleanly on 1 US Letter page).
            2. Reference the employer ONLY as "%s". NEVER include prefixes like "The Company:" or quote/paraphrase the background blurb verbatim.
            3. Open with a sharp, role-specific hook (avoid generic filler like "I am writing to apply" or "To Whom It May Concern").
            4. Explicitly map 2–3 concrete JD requirements to specific verified roles, projects, tools, certifications, or metrics from the candidate evidence.
            5. Write natural, flowing prose with strong active verbs and clean grammar:
               - NO bullet symbols (•, ⦁, □, -, *), NO headers, NO markdown, NO duplicated phrases.
               - Do NOT include header/contact details, date, recipient address block, salutation, or closing inside "coverBody".
            6. Ground EVERY technical claim and metric strictly in Verified Candidate Evidence. If no resume is provided, stay honest and never invent employers, tools, years, or metrics.

            Tone: %s
            Candidate Name: %s
            Recipient: %s
            Target Role: %s
            Company Name (use ONLY this name): %s
            %s
            Priority JD Requirements to Address:
            %s

            Job Description Excerpt (for context only — do NOT copy verbatim):
            %s

            Verified Candidate Evidence:
            %s

            Respond strictly with valid JSON:
            {
              "salutation": "Dear %s,",
              "coverBody": "Paragraph 1\\n\\nParagraph 2\\n\\nParagraph 3\\n\\nParagraph 4",
              "closing": "Sincerely,",
              "changeSummary": "One short sentence summarizing the JD requirements mapped."
            }
            """.formatted(
            employerLabel,
            safe(tone, "PROFESSIONAL"),
            safe(currentContent != null ? currentContent.fullName() : "", "Candidate"),
            recipient,
            safe(cleanRole, "the target role"),
            employerLabel,
            backgroundHint,
            formatNumbered(priorityReqs),
            truncate(safe(jobDescription, "Not provided."), 3200),
            truncate(resumeDigest, 4500),
            recipient
        );

        return executeAndSanitize(ownerId, referenceId, "COVER_LETTER_GENERATE", prompt, rawCompanyContext, cleanCompany, recipient);
    }

    @Override
    public Optional<GeneratedLetterBody> improveOldCoverLetter(
            UUID ownerId,
            UUID referenceId,
            CoverLetterContent oldContent,
            ResumeContent optionalResume,
            String targetRole,
            String jobDescription,
            String companyName,
            String rawCompanyContext,
            String tone) {
        if (!canInvokeAi(ownerId)) {
            return Optional.empty();
        }
        String fallbackCompanySource = !isBlank(rawCompanyContext)
            ? rawCompanyContext
            : (oldContent != null ? oldContent.companyDetails() : "");
        String cleanCompany = CoverLetterTextSanitizer.cleanCompanyName(companyName, fallbackCompanySource);
        String employerLabel = !cleanCompany.isBlank() ? cleanCompany : "your organization";
        String cleanRole = CoverLetterTextSanitizer.cleanRoleTitle(targetRole, jobDescription, optionalResume);
        String recipient = CoverLetterTextSanitizer.cleanRecipient(oldContent != null ? oldContent.recipient() : null);

        List<String> jdKeywords = generatorEngine.extractKeywords(jobDescription, 12);
        List<String> priorityReqs = generatorEngine.extractPriorityRequirements(jobDescription, cleanRole, fallbackCompanySource, 4);
        String resumeDigest = generatorEngine.buildStructuredResumeDigest(optionalResume, jdKeywords);
        String cleanedOldBody = CoverLetterTextSanitizer.cleanProseBody(
            oldContent != null ? oldContent.coverBody() : "",
            fallbackCompanySource,
            cleanCompany
        );
        String backgroundHint = buildBackgroundCompanyHint(fallbackCompanySource, cleanCompany);

        String prompt = """
            Rewrite and substantially elevate this existing cover letter into an executive, recruiter-ready letter.

            HARD REQUIREMENTS:
            1. Write strictly 3–4 crisp paragraphs totaling 250–350 words (must fit cleanly on 1 US Letter page).
            2. Reference the employer ONLY as "%s". NEVER include "The Company:" prefixes or verbatim company descriptions.
            3. Eliminate weak clichés ("please find attached", "I think I would be a good fit", "To Whom It May Concern"), bullet artifacts (•, ⦁, □), broken punctuation, and duplicated sentences.
            4. Explicitly map 2–3 concrete JD requirements to verified facts from the Original Cover Letter and/or Verified Resume Evidence.
            5. NEVER fabricate employers, degrees, certifications, tools, or metrics absent from the provided texts.
            6. Do NOT include header/contact details, date, recipient address block, salutation, or closing inside "coverBody".

            Tone: %s
            Target Role: %s
            Company Name (use ONLY this name): %s
            %s
            Priority JD Requirements to Address:
            %s

            Job Description Excerpt (for context only — do NOT copy verbatim):
            %s

            Original Cover Letter Body (cleaned of artifacts):
            %s

            Verified Resume Evidence (optional):
            %s

            Respond strictly with valid JSON:
            {
              "salutation": "Dear %s,",
              "coverBody": "Paragraph 1\\n\\nParagraph 2\\n\\nParagraph 3\\n\\nParagraph 4",
              "closing": "Sincerely,",
              "changeSummary": "One short sentence summarizing the improvements made."
            }
            """.formatted(
            employerLabel,
            safe(tone, "PROFESSIONAL"),
            safe(cleanRole, "the target role"),
            employerLabel,
            backgroundHint,
            formatNumbered(priorityReqs),
            truncate(safe(jobDescription, "Not provided."), 3200),
            truncate(safe(cleanedOldBody, "No existing body provided."), 3000),
            truncate(resumeDigest, 3800),
            recipient
        );

        return executeAndSanitize(ownerId, referenceId, "COVER_LETTER_IMPROVE", prompt, fallbackCompanySource, cleanCompany, recipient);
    }

    private Optional<GeneratedLetterBody> executeAndSanitize(
            UUID ownerId,
            UUID referenceId,
            String capability,
            String prompt,
            String rawCompanyContext,
            String cleanCompany,
            String recipient) {
        Optional<GeneratedLetterBody> raw = executeJsonCall(ownerId, referenceId, capability, prompt, GeneratedLetterBody.class);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        GeneratedLetterBody parsed = raw.get();
        String cleanedBody = CoverLetterTextSanitizer.cleanProseBody(parsed.coverBody(), rawCompanyContext, cleanCompany);
        if (CoverLetterTextSanitizer.countWords(cleanedBody) < 120) {
            // Too short/degenerate AI response — fall back cleanly to deterministic generator
            return Optional.empty();
        }
        return Optional.of(new GeneratedLetterBody(
            CoverLetterTextSanitizer.cleanSalutation(parsed.salutation(), recipient),
            cleanedBody,
            CoverLetterTextSanitizer.cleanClosing(parsed.closing()),
            parsed.changeSummary() == null ? "" : CoverLetterTextSanitizer.stripBulletArtifacts(parsed.changeSummary())
        ));
    }

    private boolean canInvokeAi(UUID ownerId) {
        if (!aiConfig.enabled() || aiConfig.apiKey() == null || aiConfig.apiKey().isBlank()) {
            return false;
        }
        if (ownerId == null || !subscriptionChecker.isPremium(ownerId)) {
            return false;
        }
        return !dailyBudgetExceeded();
    }

    private <T> Optional<T> executeJsonCall(
            UUID ownerId,
            UUID referenceId,
            String capability,
            String prompt,
            Class<T> responseType) {
        boolean acquired = false;
        long startedAt = System.currentTimeMillis();
        String provider = detectProvider(aiConfig.url(), aiConfig.model());
        String model = aiConfig.model();

        try {
            concurrencyGate.acquire();
            acquired = true;
            LlmResult result = "GEMINI".equals(provider) ? callGemini(prompt) : callOpenAiCompatible(prompt);
            String cleanedJson = stripFences(result.content());
            T parsed = json.read(cleanedJson, responseType);
            recordAudit(ownerId, referenceId, capability, prompt, model, "SUCCESS",
                result.inputTokens(), result.outputTokens(), System.currentTimeMillis() - startedAt, cleanedJson, null);
            return Optional.ofNullable(parsed);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            log.debug("Cover letter AI assist {} fell back to deterministic mode: {}", capability, e.getMessage());
            recordAudit(ownerId, referenceId, capability, "", model, "FAILED",
                0L, 0L, System.currentTimeMillis() - startedAt, null, "AI_COVER_LETTER_ASSIST_ERROR");
            return Optional.empty();
        } finally {
            if (acquired) concurrencyGate.release();
        }
    }

    private LlmResult callOpenAiCompatible(String prompt) throws Exception {
        String base = aiConfig.url().replaceAll("/+$", "");
        String endpoint = base.endsWith("/chat/completions") ? base : base + "/chat/completions";

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", aiConfig.model());
        body.put("messages", List.of(
            Map.of("role", "system", "content", SYSTEM_PROMPT.strip()),
            Map.of("role", "user", "content", prompt)
        ));
        body.put("response_format", Map.of("type", "json_object"));
        if (isReasoningModel(aiConfig.model())) {
            body.put("max_completion_tokens", RESERVED_TOKENS);
        } else {
            body.put("temperature", 0.45);
            body.put("max_tokens", RESERVED_TOKENS);
        }

        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(endpoint))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + aiConfig.apiKey().trim())
            .timeout(Duration.ofSeconds(aiConfig.timeoutSeconds()))
            .POST(HttpRequest.BodyPublishers.ofString(json.write(body)))
            .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("LLM endpoint HTTP " + response.statusCode());
        }
        JsonNode root = json.read(response.body());
        String content = root.path("choices").path(0).path("message").path("content").asText("");
        if (content.isBlank()) throw new IllegalStateException("Empty LLM choice content");
        return new LlmResult(content,
            root.path("usage").path("prompt_tokens").asLong(0L),
            root.path("usage").path("completion_tokens").asLong(0L));
    }

    private LlmResult callGemini(String prompt) throws Exception {
        String base = aiConfig.url().replaceAll("/+$", "");
        String endpoint = base + "/models/" + aiConfig.model() + ":generateContent";
        Map<String, Object> body = Map.of(
            "systemInstruction", Map.of("parts", List.of(Map.of("text", SYSTEM_PROMPT.strip()))),
            "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
            "generationConfig", Map.of(
                "temperature", 0.45,
                "maxOutputTokens", RESERVED_TOKENS,
                "responseMimeType", "application/json"
            )
        );

        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create(endpoint))
            .header("Content-Type", "application/json")
            .header("x-goog-api-key", aiConfig.apiKey().trim())
            .timeout(Duration.ofSeconds(aiConfig.timeoutSeconds()))
            .POST(HttpRequest.BodyPublishers.ofString(json.write(body)))
            .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200) {
            throw new IllegalStateException("Gemini endpoint HTTP " + response.statusCode());
        }
        JsonNode root = json.read(response.body());
        String content = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
        if (content.isBlank()) throw new IllegalStateException("Empty Gemini content");
        return new LlmResult(content,
            root.path("usageMetadata").path("promptTokenCount").asLong(0L),
            root.path("usageMetadata").path("candidatesTokenCount").asLong(0L));
    }

    private boolean dailyBudgetExceeded() {
        if (jdbc == null) return false;
        try {
            Long usedToday = jdbc.queryForObject(
                "SELECT COALESCE(SUM(input_tokens + output_tokens), 0) FROM ai.ai_requests WHERE requested_day = ?",
                Long.class, LocalDate.now(ZoneOffset.UTC));
            return usedToday != null && usedToday >= aiConfig.dailyTokenLimit();
        } catch (Exception ignored) {
            return false;
        }
    }

    private void recordAudit(
            UUID ownerId, UUID referenceId, String capability, String prompt, String model,
            String status, long inTokens, long outTokens, long latencyMs, String outputJson, String errorCode) {
        if (jdbc == null || ownerId == null) return;
        try {
            UUID reqId = UuidV7.next();
            UUID ref = referenceId != null ? referenceId : UuidV7.next();
            LocalDate today = LocalDate.now(ZoneOffset.UTC);
            String encryptedOut = outputJson != null ? cipher.encrypt(outputJson, "ai:" + reqId) : null;
            jdbc.update("""
                INSERT INTO ai.ai_requests (
                  id, owner_id, reference_id, capability, request_hash, prompt_version,
                  model, status, requested_day, reserved_tokens, input_tokens, output_tokens,
                  latency_ms, output_enc, error_code
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (owner_id, reference_id, capability) DO UPDATE SET
                  status = EXCLUDED.status, input_tokens = EXCLUDED.input_tokens,
                  output_tokens = EXCLUDED.output_tokens, latency_ms = EXCLUDED.latency_ms,
                  output_enc = EXCLUDED.output_enc, error_code = EXCLUDED.error_code, updated_at = now()
                """,
                reqId, ownerId, ref, capability, IdempotentCommand.hash(prompt), PROMPT_VERSION,
                model != null ? model : "gpt-4o-mini", status, today, RESERVED_TOKENS, inTokens, outTokens, latencyMs, encryptedOut, errorCode
            );
        } catch (Exception ignored) {
        }
    }

    private static String buildBackgroundCompanyHint(String rawCompanyContext, String cleanCompany) {
        if (isBlank(rawCompanyContext)) return "";
        String trimmed = rawCompanyContext.replaceAll("\\s+", " ").strip();
        if (trimmed.equalsIgnoreCase(cleanCompany) || trimmed.length() < 25) return "";
        return "Background Company Context (DO NOT quote or paste verbatim; use subtly to inform tone):\n"
            + truncate(trimmed, 300) + "\n";
    }

    private static String formatNumbered(List<String> items) {
        if (items == null || items.isEmpty()) return "1. Align candidate strengths directly with the target role.";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(i + 1).append(". ").append(items.get(i));
        }
        return sb.toString();
    }

    private static String detectProvider(String url, String model) {
        String u = url == null ? "" : url.toLowerCase(Locale.ROOT);
        String m = model == null ? "" : model.toLowerCase(Locale.ROOT);
        return (u.contains("generativelanguage.googleapis.com") || m.startsWith("gemini")) ? "GEMINI" : "OPENAI";
    }

    private static boolean isReasoningModel(String model) {
        String m = model == null ? "" : model.toLowerCase(Locale.ROOT);
        return m.startsWith("o1") || m.startsWith("o3") || m.startsWith("o4") || m.startsWith("gpt-5");
    }

    private static String stripFences(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.startsWith("```")) {
            trimmed = trimmed.replaceFirst("^```[a-zA-Z]*\\s*", "").replaceFirst("\\s*```$", "");
        }
        return trimmed.trim();
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    private static String safe(String v, String fallback) {
        return isBlank(v) ? fallback : v.strip();
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private record LlmResult(String content, long inputTokens, long outputTokens) {}
}
