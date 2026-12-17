package com.example.AI_microservices.model;

public record LlmResponse(
        String text,
        String providerUsed,
        boolean fallbackTriggered,
        long latencyMs
) {}
