package com.opticareer.app.modules.coverletter.infrastructure;

import com.opticareer.app.modules.analysis.application.SubscriptionCheckerPort;
import com.opticareer.app.modules.coverletter.application.CoverLetterAiAssistPort;
import com.opticareer.app.modules.coverletter.domain.CoverLetterContent;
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
 * Provider-agnostic AI adapter for Cover Letter generation and rewriting using configured OpenAI or Gemini API
 * for active paid subscribers when AI_ENABLED=true and within daily token limits.
 */
@Component
public class ConfigurableCoverLetterAiAdapter implements CoverLetterAiAssistPort {

    private static final Logger log = LoggerFactory.getLogger(ConfigurableCoverLetterAiAdapter.class);
    private static final String PROMPT_VERSION = "v1";
    private static final int RESERVED_TOKENS = 1600;

    private final AppProperties.Ai aiConfig;
    private final SubscriptionCheckerPort subscriptionChecker;
    private final Json json;
    private final FieldCipher cipher;
    private final @Nullable JdbcTemplate jdbc;
    private final HttpClient httpClient;
    private final Semaphore concurrencyGate;

    public ConfigurableCoverLetterAiAdapter(
            AppProperties properties,
            SubscriptionCheckerPort subscriptionChecker,
            Json json,
            FieldCipher cipher,
            @Nullable JdbcTemplate jdbc) {
        this.aiConfig = properties.ai();
        this.subscriptionChecker = subscriptionChecker;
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
            String companyDetails,
            String tone) {
        if (!canInvokeAi(ownerId)) {
            return Optional.empty();
        }
        String resumeContext = optionalResume != null
            ? truncate(json.write(optionalResume), 2800)
            : "No resume uploaded.";
        String prompt = """
            Write a crisp, persuasive 3-paragraph ATS-friendly cover letter body tailored to the job description.
            NEVER invent employers, degrees, metrics, or skills absent from the candidate resume/notes.
            Tone: %s
            Candidate Name: %s
            Recipient: %s
            Company Details: %s
            Target Role: %s
            Job Description:
            %s

            Candidate Resume Context:
            %s

            Respond strictly with valid JSON:
            {
              "salutation": "Dear Hiring Manager,",
              "coverBody": "Paragraph 1\\n\\nParagraph 2\\n\\nParagraph 3",
              "closing": "Sincerely,",
              "changeSummary": "..."
            }
            """.formatted(
            safe(tone, "PROFESSIONAL"),
            safe(currentContent != null ? currentContent.fullName() : "", "Candidate"),
            safe(currentContent != null ? currentContent.recipient() : "", "Hiring Manager"),
            safe(companyDetails, ""),
            safe(targetRole, ""),
            truncate(safe(jobDescription, ""), 1800),
            resumeContext
        );
        return executeJsonCall(ownerId, referenceId, "COVER_LETTER_GENERATE", prompt, GeneratedLetterBody.class);
    }

    @Override
    public Optional<GeneratedLetterBody> improveOldCoverLetter(
            UUID ownerId,
            UUID referenceId,
            CoverLetterContent oldContent,
            ResumeContent optionalResume,
            String targetRole,
            String jobDescription,
            String companyDetails,
            String tone) {
        if (!canInvokeAi(ownerId)) {
            return Optional.empty();
        }
        String resumeContext = optionalResume != null
            ? truncate(json.write(optionalResume), 2200)
            : "None";
        String prompt = """
            Rewrite and elevate this existing cover letter for clarity, executive tone, structure, and job-description alignment.
            NEVER invent employers, degrees, metrics, or facts not present in the original letter or resume.
            Tone: %s
            Target Role: %s
            Company Details: %s
            Job Description:
            %s

            Original Cover Letter Body:
            %s

            Optional Resume Context:
            %s

            Respond strictly with valid JSON:
            {
              "salutation": "Dear Hiring Manager,",
              "coverBody": "Paragraph 1\\n\\nParagraph 2\\n\\nParagraph 3",
              "closing": "Sincerely,",
              "changeSummary": "..."
            }
            """.formatted(
            safe(tone, "PROFESSIONAL"),
            safe(targetRole, ""),
            safe(companyDetails, oldContent != null ? oldContent.companyDetails() : ""),
            truncate(safe(jobDescription, ""), 1800),
            truncate(safe(oldContent != null ? oldContent.coverBody() : "", ""), 2400),
            resumeContext
        );
        return executeJsonCall(ownerId, referenceId, "COVER_LETTER_IMPROVE", prompt, GeneratedLetterBody.class);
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
            Map.of("role", "system", "content", "You are an ATS cover letter writing specialist. Never invent credentials or metrics. Output strict JSON only."),
            Map.of("role", "user", "content", prompt)
        ));
        body.put("response_format", Map.of("type", "json_object"));
        if (isReasoningModel(aiConfig.model())) {
            body.put("max_completion_tokens", RESERVED_TOKENS);
        } else {
            body.put("temperature", 0.3);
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
            "systemInstruction", Map.of("parts", List.of(Map.of(
                "text", "You are an ATS cover letter writing specialist. Never invent credentials or metrics. Output strict JSON only."
            ))),
            "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
            "generationConfig", Map.of("temperature", 0.3, "maxOutputTokens", RESERVED_TOKENS, "responseMimeType", "application/json")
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

    private static String safe(String v, String fallback) {
        return v == null || v.isBlank() ? fallback : v.strip();
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private record LlmResult(String content, long inputTokens, long outputTokens) {}
}
