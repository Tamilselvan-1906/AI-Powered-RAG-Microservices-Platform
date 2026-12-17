package com.example.AI_microservices.service;

import com.example.AI_microservices.event.DocumentIngestedEvent;
import com.example.AI_microservices.event.QueryProcessedEvent;

/**
 * Transport boundary for analytics events. Kafka is used when {@code app.kafka.enabled=true};
 * otherwise events are handled in-process so the platform runs without a broker.
 */
public interface EventPublisher {

    void publishDocumentIngested(DocumentIngestedEvent event);

    void publishQueryProcessed(QueryProcessedEvent event);

    /** @return "kafka" or "local" */
    String transport();
}
