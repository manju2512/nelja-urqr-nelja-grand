package com.thoogudeepa.enterprise.dto;

import jakarta.validation.constraints.NotBlank;

public class AuthDtos {
    public record LoginRequest(
            @NotBlank(message = "PIN is required") String pin,
            String staffId,
            String role
    ) {}

    public record LoginResponse(
            boolean success,
            String token,
            String staffId,
            String name,
            String role,
            String assignedSection
    ) {}
}
