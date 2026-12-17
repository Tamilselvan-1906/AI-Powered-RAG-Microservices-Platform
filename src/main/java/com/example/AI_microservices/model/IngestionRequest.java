package com.example.AI_microservices.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record IngestionRequest(
        @NotBlank(message = "content must not be blank")
        @Size(max = 200000, message = "content must be at most 200000 characters")
        String content,

        @NotBlank(message = "sourceId must not be blank")
        @Size(max = 200, message = "sourceId must be at most 200 characters")
        String sourceId
) {}
