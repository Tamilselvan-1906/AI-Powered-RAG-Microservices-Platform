package com.example.AI_microservices.service;

import com.example.AI_microservices.event.QueryProcessedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Query analytics consumer for the {@code query.processed} topic. Records consumed events
 * in the event log, which backs the {@code /api/events} analytics endpoint.
 */
@Service
public class QueryEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(QueryEventConsumer.class);

    private final EventLogService eventLogService;

    public QueryEventConsumer(EventLogService eventLogService) {
        this.eventLogService = eventLogService;
    }

    @KafkaListener(
            id = "query-processed-consumer",
            topics = "${app.kafka.topics.query-processed:query.processed}",
            groupId = "${app.kafka.consumer-group:ai-rag-platform}")
    public void handleQueryEvent(QueryProcessedEvent event) {
        log.info("Consumed query.processed event: conversationId={}, intent={}, provider={}",
                event.conversationId(), event.intent(), event.providerUsed());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("conversationId", event.conversationId());
        payload.put("query", event.query());
        payload.put("intent", event.intent());
        payload.put("providerUsed", event.providerUsed());
        payload.put("answerPreview", preview(event.answer(), 160));
        payload.put("eventTimestamp", event.timestamp());
        eventLogService.record("query.processed", "kafka", payload);
    }

    private static String preview(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "...";
    }
}
