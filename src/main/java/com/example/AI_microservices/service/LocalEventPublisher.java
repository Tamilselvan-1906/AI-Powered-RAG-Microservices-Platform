package com.example.AI_microservices.service;

import com.example.AI_microservices.event.DocumentIngestedEvent;
import com.example.AI_microservices.event.QueryProcessedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * In-process replacement for Kafka for zero-config local runs and Render's free tier.
 * Events are logged and recorded in {@link EventLogService} so /api/events behaves the same.
 */
@Service
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "false", matchIfMissing = true)
public class LocalEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(LocalEventPublisher.class);

    private final EventLogService eventLogService;

    public LocalEventPublisher(EventLogService eventLogService) {
        this.eventLogService = eventLogService;
    }

    @Override
    public void publishDocumentIngested(DocumentIngestedEvent event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sourceId", event.sourceId());
        payload.put("contentLength", event.content() == null ? 0 : event.content().length());
        payload.put("eventTimestamp", event.timestamp());
        eventLogService.record("document.ingested", "local", payload);
        log.info("Recorded local event document.ingested sourceId={}", event.sourceId());
    }

    @Override
    public void publishQueryProcessed(QueryProcessedEvent event) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("conversationId", event.conversationId());
        payload.put("query", event.query());
        payload.put("intent", event.intent());
        payload.put("providerUsed", event.providerUsed());
        payload.put("answerPreview", preview(event.answer(), 160));
        payload.put("eventTimestamp", event.timestamp());
        eventLogService.record("query.processed", "local", payload);
        log.info("Recorded local event query.processed conversationId={} intent={} provider={}",
                event.conversationId(), event.intent(), event.providerUsed());
    }

    @Override
    public String transport() {
        return "local";
    }

    private static String preview(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
