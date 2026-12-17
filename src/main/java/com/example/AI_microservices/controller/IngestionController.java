package com.example.AI_microservices.controller;

import com.example.AI_microservices.config.SecurityUtils;
import com.example.AI_microservices.event.DocumentIngestedEvent;
import com.example.AI_microservices.model.IngestionRequest;
import com.example.AI_microservices.service.DocumentIngestionService;
import com.example.AI_microservices.service.EventPublisher;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class IngestionController {

    private final DocumentIngestionService documentIngestionService;
    private final EventPublisher eventPublisher;

    public IngestionController(DocumentIngestionService documentIngestionService,
                               EventPublisher eventPublisher) {
        this.documentIngestionService = documentIngestionService;
        this.eventPublisher = eventPublisher;
    }

    @PostMapping("/ingest")
    public ResponseEntity<Map<String, Object>> ingest(@Valid @RequestBody IngestionRequest request,
                                                      Authentication authentication) {
        String username = SecurityUtils.username(authentication);
        DocumentIngestionService.IngestionOutcome outcome =
                documentIngestionService.ingest(request.content(), request.sourceId(), username);

        eventPublisher.publishDocumentIngested(new DocumentIngestedEvent(
                outcome.sourceId(), request.content(), System.currentTimeMillis()));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("sourceId", outcome.sourceId());
        body.put("chunksCreated", outcome.chunksCreated());
        body.put("characters", outcome.characters());
        body.put("replaced", outcome.replaced());
        body.put("status", outcome.replaced() ? "updated" : "ingested");
        body.put("eventTransport", eventPublisher.transport());
        return ResponseEntity.ok(body);
    }

    @GetMapping("/documents")
    public Map<String, Object> documents() {
        List<?> documents = documentIngestionService.listDocuments();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("count", documents.size());
        body.put("documents", documents);
        return body;
    }
}
