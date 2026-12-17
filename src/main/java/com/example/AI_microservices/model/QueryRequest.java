package com.example.AI_microservices.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record QueryRequest(
        @NotBlank(message = "query must not be blank")
        @Size(max = 2000, message = "query must be at most 2000 characters")
        String query,

        @Size(max = 100, message = "conversationId must be at most 100 characters")
        String conversationId
) {}
