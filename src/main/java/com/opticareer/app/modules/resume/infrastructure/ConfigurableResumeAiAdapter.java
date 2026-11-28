package com.opticareer.app.modules.resume.infrastructure;

import com.opticareer.app.modules.analysis.application.SubscriptionCheckerPort;
import com.opticareer.app.modules.resume.application.ResumeAiAssistPort;
import com.opticareer.app.modules.resume.domain.ResumeBuilderAssistantEngine.ImprovedBullet;
import com.opticareer.app.modules.resume.domain.ResumeBuilderAssistantEngine.SummaryOption;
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
 * Provider-agnostic AI assistant adapter for Resume Builder using configured OpenAI or Gemini API
 * exclusively for active paid subscribers when AI_ENABLED=true and within daily token limits.
 */
@Component
public class ConfigurableResumeAiAdapter implements ResumeAiAssistPort {

    private static final Logger log = LoggerFactory.getLogger(ConfigurableResumeAiAdapter.class);
    private static final String PROMPT_VERSION = "v1";
    private static final int RESERVED_TOKENS = 2000;

    private final AppProperties.Ai aiConfig;
    private final SubscriptionCheckerPort subscriptionChecker;
    private final Json json;
    private final FieldCipher cipher;
    private final @Nullable JdbcTemplate jdbc;
    private final HttpClient httpClient;
    private final Semaphore concurrencyGate;

    public ConfigurableResumeAiAdapter(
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
    public Optional<TailoredAiPatch> enhanceQuickTailor(
            UUID ownerId,
            UUID referenceId,
            ResumeContent baselineTailored,
            String targetRole,
            String jobDescription) {
        if (!canInvokeAi(ownerId)) {
            return Optional.empty();
        }
        String prompt = """
            Tailor this candidate resume cleanly to the target role/JD WITHOUT inventing employers, degrees, dates, metrics, or unverified skills.
            Target Role: %s
            Job Description:
            %s

            Current Summary: %s
            Current Core Skills: %s
            Current Experience JSON: %s

            Respond strictly with valid JSON:
            {
              "targetedSummary": "...",
              "prioritizedCoreSkills": ["..."],
              "refinedExperienceBullets": [{"index": 0, "bullets": ["..."]}],
              "summaryChangeNote": "..."
            }
            """.formatted(
            safe(targetRole),
            truncate(safe(jobDescription), 1800),
            safe(baselineTailored.summary()),
            String.join(", ", baselineTailored.skills().coreSkills()),
            truncate(json.write(baselineTailored.experience()), 3000)
        );
        return executeJsonCall(ownerId, referenceId, "RESUME_QUICK_TAILOR", prompt, TailoredAiPatch.class);
    }

    @Override
    public Optional<List<ImprovedBullet>> improveBulletsWithAi(
            UUID ownerId,
            List<String> bullets,
            String contextTitle,
            String targetRole) {
        if (!canInvokeAi(ownerId) || bullets == null || bullets.isEmpty()) {
            return Optional.empty();
        }
        String prompt = """
            Improve these resume bullet points using strong action verbs and crisp ATS-friendly phrasing. Never fabricate numbers not present in the original text.
            Role/Context: %s | Target Role: %s
            Bullets: %s

            Respond strictly with valid JSON:
            {
              "bullets": [
                {"original": "...", "improved": "...", "reason": "..."}
              ]
            }
            """.formatted(safe(contextTitle), safe(targetRole), json.write(bullets));

        return executeJsonCall(ownerId, UuidV7.next(), "RESUME_IMPROVE_BULLETS", prompt, BulletListWrapper.class)
            .map(w -> w.bullets() != null ? w.bullets() : List.of());
    }

    @Override
    public Optional<List<SummaryOption>> generateSummariesWithAi(
            UUID ownerId,
            ResumeContent content,
            String targetRole,
            String level) {
        if (!canInvokeAi(ownerId)) {
            return Optional.empty();
        }
        String prompt = """
            Generate 3 distinct 45-75 word ATS-ready professional summaries grounded strictly in the candidate's facts below.
            Target Role: %s (%s)
            Candidate Core Skills: %s
            Experience Headlines: %s

            Respond strictly with valid JSON:
            {
              "options": [
                {"style": "Results-Driven", "text": "...", "wordCount": 55},
                {"style": "Technical Specialist", "text": "...", "wordCount": 58},
                {"style": "Concise ATS", "text": "...", "wordCount": 48}
              ]
            }
            """.formatted(
            safe(targetRole),
            safe(level),
            String.join(", ", content.skills().coreSkills()),
            truncate(json.write(content.experience()), 1800)
        );

        return executeJsonCall(ownerId, UuidV7.next(), "RESUME_GENERATE_SUMMARIES", prompt, SummaryListWrapper.class)
            .map(w -> w.options() != null ? w.options() : List.of());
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
            log.debug("Resume AI assist {} fell back to deterministic mode: {}", capability, e.getMessage());
            recordAudit(ownerId, referenceId, capability, "", model, "FAILED",
                0L, 0L, System.currentTimeMillis() - startedAt, null, "AI_RESUME_ASSIST_ERROR");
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
            Map.of("role", "system", "content", "You are an ATS resume writing specialist. Never invent credentials or experience. Output strict JSON only."),
            Map.of("role", "user", "content", prompt)
        ));
        body.put("response_format", Map.of("type", "json_object"));
        if (isReasoningModel(aiConfig.model())) {
            body.put("max_completion_tokens", 1600);
        } else {
            body.put("temperature", 0.25);
            body.put("max_tokens", 1600);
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
                "text", "You are an ATS resume writing specialist. Never invent credentials or experience. Output strict JSON only."
            ))),
            "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
            "generationConfig", Map.of("temperature", 0.25, "maxOutputTokens", 1600, "responseMimeType", "application/json")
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
            throw new IllegalStateException("Gemini API HTTP " + response.statusCode());
        }
        JsonNode root = json.read(response.body());
        String content = root.path("candidates").path(0).path("content").path("parts").path(0).path("text").asText("");
        if (content.isBlank()) throw new IllegalStateException("Empty Gemini response");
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
        } catch (Exception e) {
            return false;
        }
    }

    private void recordAudit(
            UUID ownerId, UUID referenceId, String capability, String prompt,
            String model, String status, long inTok, long outTok,
            long latencyMs, String outputJson, String errorCode) {
        if (jdbc == null) return;
        try {
            UUID reqId = UuidV7.next();
            LocalDate today = LocalDate.now(ZoneOffset.UTC);
            String encrypted = outputJson != null ? cipher.encrypt(outputJson, "ai:" + reqId) : null;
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
                reqId, ownerId, referenceId, capability, IdempotentCommand.hash(prompt), PROMPT_VERSION,
                model, status, today, RESERVED_TOKENS, inTok, outTok, latencyMs, encrypted, errorCode
            );
        } catch (Exception e) {
            log.debug("Failed recording AI usage audit for {}: {}", capability, e.getMessage());
        }
    }

    private static String detectProvider(String url, String model) {
        String u = url != null ? url.toLowerCase(Locale.ROOT) : "";
        if (u.contains("generativelanguage.googleapis.com") && !u.contains("/openai")) {
            return "GEMINI";
        }
        return u.contains("openai.com") ? "OPENAI" : "OPENAI_COMPAT";
    }

    private static boolean isReasoningModel(String model) {
        if (model == null) return false;
        String m = model.toLowerCase(Locale.ROOT);
        return m.startsWith("o1") || m.startsWith("o3") || m.startsWith("o4") || m.startsWith("gpt-5");
    }

    private static String stripFences(String raw) {
        String t = raw.trim();
        if (t.startsWith("```")) {
            t = t.replaceFirst("^```(?:json)?\\s*", "").replaceFirst("\\s*```$", "");
        }
        return t.trim();
    }

    private static String safe(String s) {
        return s != null ? s : "";
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }

    private record LlmResult(String content, long inputTokens, long outputTokens) {}
    private record BulletListWrapper(List<ImprovedBullet> bullets) {}
    private record SummaryListWrapper(List<SummaryOption> options) {}
}
