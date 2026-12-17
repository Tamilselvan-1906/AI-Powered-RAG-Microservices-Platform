package com.example.AI_microservices.service;

import com.example.AI_microservices.model.LlmResponse;
import org.junit.jupiter.api.Test;
import org.springframework.ai.openai.OpenAiChatModel;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class LlmRouterServiceTest {

    private LlmRouterService router(String apiKey, boolean liveEnabled) {
        return new LlmRouterService(
                mock(OpenAiChatModel.class),
                new EventLogService(50),
                liveEnabled,
                "groq",
                "test-model",
                apiKey);
    }

    @Test
    void reportsConfiguredOnlyWithARealApiKey() {
        assertThat(router("local-no-key", true).isLlmConfigured()).isFalse();
        assertThat(router("", true).isLlmConfigured()).isFalse();
        assertThat(router("gsk_test_key", false).isLlmConfigured()).isFalse();
        assertThat(router("gsk_test_key", true).isLlmConfigured()).isTrue();
    }

    @Test
    void generateFailsFastWhenProviderIsMissing() {
        // Resilience4j (in the running application) turns this into a fallback response;
        // the plain unit test verifies the fast-fail contract.
        LlmRouterService service = router("local-no-key", true);
        assertThatThrownBy(() -> service.generate("prompt", "context"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("GROQ_API_KEY");
    }

    @Test
    void fallbackReturnsContextWhenAvailable() {
        LlmResponse response = router("local-no-key", true)
                .fallbackGenerate("prompt", "[1] Refunds are processed within 14 days.",
                        new IllegalStateException("provider down"));

        assertThat(response.fallbackTriggered()).isTrue();
        assertThat(response.providerUsed()).isEqualTo("fallback");
        assertThat(response.text()).contains("Refunds are processed within 14 days.");
    }

    @Test
    void fallbackIsRecordedInTheEventLog() {
        EventLogService eventLog = new EventLogService(50);
        LlmRouterService service = new LlmRouterService(
                mock(OpenAiChatModel.class), eventLog, true, "groq", "test-model", "local-no-key");

        service.fallbackGenerate("prompt", "", new IllegalStateException("timeout"));

        List<EventLogService.EventEntry> events = eventLog.recent("llm.fallback", 10);
        assertThat(events).hasSize(1);
        assertThat(events.get(0).transport()).isEqualTo("resilience4j");
        assertThat(events.get(0).payload()).containsKey("reason");
    }
}
