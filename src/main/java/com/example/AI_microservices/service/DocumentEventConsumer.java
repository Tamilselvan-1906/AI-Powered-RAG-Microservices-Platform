package com.example.AI_microservices.service;

import com.example.AI_microservices.event.DocumentIngestedEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Consumes {@code document.ingested} analytics events. Only active when Kafka is enabled
 * (see KafkaConfig + @EnableKafka).
 */
@Service
public class DocumentEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(DocumentEventConsumer.class);

    private final EventLogService eventLogService;

    public DocumentEventConsumer(EventLogService eventLogService) {
        this.eventLogService = eventLogService;
    }

    @KafkaListener(
            id = "document-ingested-consumer",
            topics = "${app.kafka.topics.document-ingested:document.ingested}",
            groupId = "${app.kafka.consumer-group:ai-rag-platform}")
    public void handleDocumentIngested(DocumentIngestedEvent event) {
        log.info("Consumed document.ingested event: sourceId={}, contentLength={}",
                event.sourceId(), event.content() == null ? 0 : event.content().length());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sourceId", event.sourceId());
        payload.put("contentLength", event.content() == null ? 0 : event.content().length());
        payload.put("eventTimestamp", event.timestamp());
        eventLogService.record("document.ingested", "kafka", payload);
    }
}
