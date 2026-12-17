package com.example.AI_microservices.model;

import java.util.List;

public record QueryResponse(
        String answer,
        Intent intentUsed,
        String providerUsed,
        boolean fallbackTriggered,
        String conversationId,
        List<SourceCitation> sources
) {}
