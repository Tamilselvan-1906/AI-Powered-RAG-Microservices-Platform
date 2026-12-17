package com.example.AI_microservices.controller;

import com.example.AI_microservices.service.EventLogService;
import com.example.AI_microservices.service.EventPublisher;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/events")
public class EventsController {

    private final EventLogService eventLogService;
    private final EventPublisher eventPublisher;

    public EventsController(EventLogService eventLogService, EventPublisher eventPublisher) {
        this.eventLogService = eventLogService;
        this.eventPublisher = eventPublisher;
    }

    @GetMapping
    public Map<String, Object> recentEvents(
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "50") int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        List<EventLogService.EventEntry> events = eventLogService.recent(type, safeLimit);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("transport", eventPublisher.transport());
        body.put("totalRecorded", eventLogService.totalRecorded());
        body.put("count", events.size());
        body.put("events", events);
        return body;
    }
}
