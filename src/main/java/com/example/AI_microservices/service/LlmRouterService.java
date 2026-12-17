package com.example.AI_microservices.service;

import com.example.AI_microservices.model.LlmResponse;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Single entry point for chat completions. Every call is wrapped in a Resilience4j
 * circuit breaker + exponential-backoff retry; failures are logged and recorded in the
 * event log, then served by a graceful fallback (extractive context when available).
 */
@Service
public class LlmRouterService {

    private static final Logger log = LoggerFactory.getLogger(LlmRouterService.class);

    private final OpenAiChatModel chatModel;
    private final EventLogService eventLogService;
    private final String providerName;
    private final String modelName;
    private final boolean liveEnabled;
    private final String apiKey;

    public LlmRouterService(
            OpenAiChatModel chatModel,
            EventLogService eventLogService,
            @Value("${app.llm.live-enabled:true}") boolean liveEnabled,
            @Value("${app.llm.provider-name:groq}") String providerName,
            @Value("${app.llm.model:unknown}") String modelName,
            @Value("${spring.ai.openai.api-key:}") String apiKey) {
        this.chatModel = chatModel;
        this.eventLogService = eventLogService;
        this.liveEnabled = liveEnabled;
        this.providerName = providerName;
        this.modelName = modelName;
        this.apiKey = apiKey;
    }

    @Retry(name = "llmRouter", fallbackMethod = "fallbackGenerate")
    @CircuitBreaker(name = "llmRouter", fallbackMethod = "fallbackGenerate")
    public LlmResponse generate(String promptText, String fallbackContext) {
        if (!isLlmConfigured()) {
            // IllegalArgumentException is ignored by the retry policy, so this fails fast.
            throw new IllegalArgumentException(liveEnabled
                    ? "LLM provider is not configured (set GROQ_API_KEY)"
                    : "Live LLM calls are disabled (LLM_LIVE_ENABLED=false)");
        }

        long startNanos = System.nanoTime();
        try {
            ChatResponse response = chatModel.call(new Prompt(promptText));
            String text = extractText(response);
            if (!StringUtils.hasText(text)) {
                throw new IllegalStateException("LLM provider returned an empty response");
            }
            long latencyMs = (System.nanoTime() - startNanos) / 1_000_000;
            log.info("LLM call succeeded provider={} model={} latencyMs={}", providerName, modelName, latencyMs);
            return new LlmResponse(text.trim(), providerName, false, latencyMs);
        } catch (IllegalStateException e) {
            log.error("LLM call failed provider={} model={}: {}", providerName, modelName, e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("LLM call failed provider={} model={}: {}", providerName, modelName, rootMessage(e));
            throw new IllegalStateException("LLM provider call failed: " + rootMessage(e), e);
        }
    }

    /**
     * Resilience4j fallback. Runs when the circuit is open, retries are exhausted, or the
     * provider is not configured. Never throws.
     */
    public LlmResponse fallbackGenerate(String promptText, String fallbackContext, Throwable ex) {
        String reason = rootMessage(ex);
        log.warn("LLM fallback triggered provider={} model={} reason={}", providerName, modelName, reason);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("provider", providerName);
        payload.put("model", modelName);
        payload.put("reason", truncate(reason, 300));
        eventLogService.record("llm.fallback", "resilience4j", payload);

        String answer;
        if (StringUtils.hasText(fallbackContext)) {
            answer = "The AI provider is temporarily unavailable, so here is the most relevant information "
                    + "retrieved from the knowledge base:\n\n" + truncate(fallbackContext.trim(), 1200);
        } else {
            answer = "I'm sorry, the AI assistant is temporarily unavailable. Please try again in a moment.";
        }
        return new LlmResponse(answer, "fallback", true, 0);
    }

    public boolean isLlmConfigured() {
        return liveEnabled
                && StringUtils.hasText(apiKey)
                && !apiKey.startsWith("local-no-key")
                && !apiKey.contains("YOUR_");
    }

    private static String extractText(ChatResponse response) {
        if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
            return null;
        }
        return response.getResult().getOutput().getText();
    }

    private static String rootMessage(Throwable throwable) {
        if (throwable == null) {
            return "unknown error";
        }
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return StringUtils.hasText(message) ? message : current.getClass().getSimpleName();
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
