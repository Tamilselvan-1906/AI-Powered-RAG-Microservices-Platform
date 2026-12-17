package com.example.AI_microservices.service;

import com.example.AI_microservices.event.DocumentIngestedEvent;
import com.example.AI_microservices.event.QueryProcessedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
@ConditionalOnProperty(name = "app.kafka.enabled", havingValue = "true")
public class KafkaEventPublisher implements EventPublisher {

    private static final Logger log = LoggerFactory.getLogger(KafkaEventPublisher.class);

    private final KafkaTemplate<String, Object> kafkaTemplate;
    private final EventLogService eventLogService;
    private final String documentTopic;
    private final String queryTopic;

    public KafkaEventPublisher(
            KafkaTemplate<String, Object> kafkaTemplate,
            EventLogService eventLogService,
            @org.springframework.beans.factory.annotation.Value("${app.kafka.topics.document-ingested:document.ingested}") String documentTopic,
            @org.springframework.beans.factory.annotation.Value("${app.kafka.topics.query-processed:query.processed}") String queryTopic) {
        this.kafkaTemplate = kafkaTemplate;
        this.eventLogService = eventLogService;
        this.documentTopic = documentTopic;
        this.queryTopic = queryTopic;
    }

    @Override
    public void publishDocumentIngested(DocumentIngestedEvent event) {
        send(documentTopic, event.sourceId(), event, "document.ingested", Map.of("sourceId", event.sourceId()));
    }

    @Override
    public void publishQueryProcessed(QueryProcessedEvent event) {
        send(queryTopic, event.conversationId(), event, "query.processed",
                Map.of("conversationId", event.conversationId(), "intent", event.intent()));
    }

    @Override
    public String transport() {
        return "kafka";
    }

    private void send(String topic, String key, Object event, String eventType, Map<String, ?> summary) {
        try {
            kafkaTemplate.send(topic, key, event).whenComplete((result, ex) -> {
                if (ex != null) {
                    log.error("Failed to publish {} to Kafka topic {}: {}", eventType, topic, ex.getMessage());
                    recordFailure(eventType, topic, summary, ex);
                } else if (result != null) {
                    log.info("Published {} to Kafka topic {} (partition={}, offset={})",
                            eventType, topic, result.getRecordMetadata().partition(), result.getRecordMetadata().offset());
                }
            });
        } catch (Exception e) {
            log.error("Failed to publish {} to Kafka topic {}: {}", eventType, topic, e.getMessage());
            recordFailure(eventType, topic, summary, e);
        }
    }

    private void recordFailure(String eventType, String topic, Map<String, ?> summary, Throwable error) {
        Map<String, Object> payload = new LinkedHashMap<>(summary);
        payload.put("topic", topic);
        payload.put("error", String.valueOf(error.getMessage()));
        eventLogService.record("event.publish.failed", "kafka", payload);
    }
}
