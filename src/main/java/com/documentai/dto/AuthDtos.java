package com.documentai.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public class AuthDtos {

    public record RegisterRequest(
            @NotBlank String name,
            @NotBlank @Size(min = 3, max = 50) String username,
            @NotBlank @Email String email,
            @NotBlank @Size(min = 8, max = 100) String password
    ) {
    }

    public record LoginRequest(
            @NotBlank String email, // email or username
            @NotBlank String password
    ) {
    }

    public record AuthResponse(
            String token,
            String tokenType,
            String userId,
            String username,
            String email,
            String role
    ) {
    }
}