package com.example.AI_microservices.model;

public record SourceCitation(
        String sourceId,
        int chunkIndex,
        double score,
        String snippet
) {}
