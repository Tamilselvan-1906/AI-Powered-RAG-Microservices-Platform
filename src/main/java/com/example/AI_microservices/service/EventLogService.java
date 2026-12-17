package com.example.AI_microservices.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Bounded in-memory event/analytics log used by the {@code /api/events} endpoint and by
 * the in-process event transport. Kafka consumers (when enabled) also write here.
 */
@Service
public class EventLogService {

    public record EventEntry(
            long id,
            String type,
            String transport,
            Map<String, Object> payload,
            Instant timestamp
    ) {}

    private final Deque<EventEntry> entries = new ArrayDeque<>();
    private final AtomicLong sequence = new AtomicLong();
    private final int maxEntries;

    public EventLogService(@Value("${app.events.max-entries:250}") int maxEntries) {
        this.maxEntries = Math.max(10, maxEntries);
    }

    public synchronized void record(String type, String transport, Map<String, Object> payload) {
        EventEntry entry = new EventEntry(
                sequence.incrementAndGet(),
                type,
                transport,
                payload == null ? Map.of() : new LinkedHashMap<>(payload),
                Instant.now());
        entries.addFirst(entry);
        while (entries.size() > maxEntries) {
            entries.pollLast();
        }
    }

    public synchronized List<EventEntry> recent(String type, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, maxEntries));
        List<EventEntry> result = new ArrayList<>();
        for (EventEntry entry : entries) {
            if (type == null || type.isBlank() || entry.type().equalsIgnoreCase(type)) {
                result.add(entry);
                if (result.size() >= safeLimit) {
                    break;
                }
            }
        }
        return result;
    }

    public long totalRecorded() {
        return sequence.get();
    }
}
