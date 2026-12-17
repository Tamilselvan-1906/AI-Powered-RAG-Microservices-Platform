package com.example.AI_microservices.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank(message = "username is required")
        @Size(min = 3, max = 32, message = "username must be between 3 and 32 characters")
        @Pattern(regexp = "^[A-Za-z0-9._-]+$", message = "username may only contain letters, digits, '.', '_' and '-'")
        String username,

        @NotBlank(message = "password is required")
        @Size(min = 8, max = 72, message = "password must be between 8 and 72 characters")
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d).+$",
                message = "password must contain at least one uppercase letter, one lowercase letter and one digit")
        String password
) {}
