package com.example.AI_microservices.controller;

import com.example.AI_microservices.config.SecurityUtils;
import com.example.AI_microservices.model.ChatMessage;
import com.example.AI_microservices.model.QueryRequest;
import com.example.AI_microservices.model.QueryResponse;
import com.example.AI_microservices.service.ChatHistoryService;
import com.example.AI_microservices.service.RagQueryService;
import com.example.AI_microservices.service.RetrievalService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import org.springframework.data.domain.Page;
import org.springframework.security.core.Authentication;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Validated
@RestController
@RequestMapping("/api/query")
public class QueryController {

    private final RagQueryService ragQueryService;
    private final ChatHistoryService chatHistoryService;
    private final RetrievalService retrievalService;

    public QueryController(RagQueryService ragQueryService,
                           ChatHistoryService chatHistoryService,
                           RetrievalService retrievalService) {
        this.ragQueryService = ragQueryService;
        this.chatHistoryService = chatHistoryService;
        this.retrievalService = retrievalService;
    }

    @PostMapping
    public QueryResponse handleQuery(@Valid @RequestBody QueryRequest request, Authentication authentication) {
        return ragQueryService.answer(request, SecurityUtils.username(authentication));
    }

    @GetMapping("/history/{conversationId}")
    public List<ChatMessage> getConversationHistory(
            @PathVariable @Size(max = 100, message = "conversationId must be at most 100 characters") String conversationId,
            Authentication authentication) {
        return chatHistoryService.getConversationHistory(SecurityUtils.username(authentication), conversationId);
    }

    @GetMapping("/history")
    public Map<String, Object> getUserHistory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            Authentication authentication) {
        Page<ChatMessage> result = chatHistoryService.getUserHistory(
                SecurityUtils.username(authentication), page, size);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("items", result.getContent());
        body.put("page", result.getNumber());
        body.put("size", result.getSize());
        body.put("totalItems", result.getTotalElements());
        body.put("totalPages", result.getTotalPages());
        return body;
    }

    /**
     * Retrieval inspection endpoint: returns the ranked chunks and similarity scores that
     * the router would consider, without calling the LLM.
     */
    @GetMapping("/test-retrieval")
    public Map<String, Object> testRetrieval(@RequestParam String query) {
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("query must not be blank");
        }
        RetrievalService.RetrievalResult retrieval = retrievalService.retrieve(query);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("query", query);
        body.put("topScore", retrieval.topScore());
        body.put("chunksUsed", retrieval.chunksUsed());
        body.put("sources", retrieval.sources());
        body.put("context", retrieval.contextText());
        return body;
    }
}
