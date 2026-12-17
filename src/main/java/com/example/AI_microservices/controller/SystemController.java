package com.example.AI_microservices.controller;

import com.example.AI_microservices.model.IngestedDocument;
import com.example.AI_microservices.service.DocumentIngestionService;
import com.example.AI_microservices.service.EventLogService;
import com.example.AI_microservices.service.EventPublisher;
import com.example.AI_microservices.service.LlmRouterService;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.sql.DataSource;
import java.sql.Connection;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class SystemController {

    private final Environment environment;
    private final DataSource dataSource;
    private final DocumentIngestionService documentIngestionService;
    private final EventLogService eventLogService;
    private final EventPublisher eventPublisher;
    private final LlmRouterService llmRouterService;
    private final ObjectProvider<CircuitBreakerRegistry> circuitBreakerRegistry;
    private final boolean requireAuth;
    private final boolean kafkaEnabled;
    private final boolean persistVectorStore;
    private final String llmProvider;
    private final String llmModel;
    private final String embeddingModelResource;

    public SystemController(
            Environment environment,
            DataSource dataSource,
            DocumentIngestionService documentIngestionService,
            EventLogService eventLogService,
            EventPublisher eventPublisher,
            LlmRouterService llmRouterService,
            ObjectProvider<CircuitBreakerRegistry> circuitBreakerRegistry,
            @Value("${app.security.require-auth:true}") boolean requireAuth,
            @Value("${app.kafka.enabled:false}") boolean kafkaEnabled,
            @Value("${app.vector-store.persist:false}") boolean persistVectorStore,
            @Value("${app.llm.provider-name:groq}") String llmProvider,
            @Value("${app.llm.model:unknown}") String llmModel,
            @Value("${app.embedding.model-resource:}") String embeddingModelResource) {
        this.environment = environment;
        this.dataSource = dataSource;
        this.documentIngestionService = documentIngestionService;
        this.eventLogService = eventLogService;
        this.eventPublisher = eventPublisher;
        this.llmRouterService = llmRouterService;
        this.circuitBreakerRegistry = circuitBreakerRegistry;
        this.requireAuth = requireAuth;
        this.kafkaEnabled = kafkaEnabled;
        this.persistVectorStore = persistVectorStore;
        this.llmProvider = llmProvider;
        this.llmModel = llmModel;
        this.embeddingModelResource = embeddingModelResource;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        String[] activeProfiles = environment.getActiveProfiles();
        List<IngestedDocument> documents = documentIngestionService.listDocuments();
        long totalChunks = documents.stream().mapToLong(IngestedDocument::getChunkCount).sum();

        Map<String, Object> llm = new LinkedHashMap<>();
        llm.put("provider", llmProvider);
        llm.put("model", llmModel);
        llm.put("configured", llmRouterService.isLlmConfigured());

        Map<String, Object> embeddings = new LinkedHashMap<>();
        embeddings.put("engine", "ONNX all-MiniLM-L6-v2 (quantized)");
        embeddings.put("local", true);
        embeddings.put("source", embeddingModelResource.startsWith("http")
                ? "cached-download"
                : (embeddingModelResource.startsWith("classpath:") ? "bundled" : "file"));

        Map<String, Object> vectorStore = new LinkedHashMap<>();
        vectorStore.put("documents", documents.size());
        vectorStore.put("chunks", totalChunks);
        vectorStore.put("persistence", persistVectorStore ? "file-snapshot" : "in-memory");

        Map<String, Object> events = new LinkedHashMap<>();
        events.put("transport", eventPublisher.transport());
        events.put("kafkaEnabled", kafkaEnabled);
        events.put("recorded", eventLogService.totalRecorded());

        Map<String, Object> auth = new LinkedHashMap<>();
        auth.put("required", requireAuth);
        auth.put("scheme", "Bearer JWT");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("status", "UP");
        body.put("service", "ai-rag-microservices-platform");
        body.put("timestamp", Instant.now().toString());
        body.put("profiles", activeProfiles.length == 0 ? List.of("default") : List.of(activeProfiles));
        body.put("database", databaseDescription());
        body.put("llm", llm);
        body.put("embeddings", embeddings);
        body.put("vectorStore", vectorStore);
        body.put("events", events);
        body.put("auth", auth);
        body.put("circuitBreaker", circuitBreakerState());
        return body;
    }

    @GetMapping("/ping")
    public Map<String, Object> ping() {
        return Map.of("message", "pong", "timestamp", Instant.now().toString());
    }

    private String databaseDescription() {
        try (Connection connection = dataSource.getConnection()) {
            var meta = connection.getMetaData();
            return meta.getDatabaseProductName() + " " + meta.getDatabaseProductVersion();
        } catch (Exception e) {
            return "unavailable";
        }
    }

    private String circuitBreakerState() {
        CircuitBreakerRegistry registry = circuitBreakerRegistry.getIfAvailable();
        if (registry == null) {
            return "UNKNOWN";
        }
        return registry.find("llmRouter")
                .map(cb -> cb.getState().name())
                .orElse("UNKNOWN");
    }
}
