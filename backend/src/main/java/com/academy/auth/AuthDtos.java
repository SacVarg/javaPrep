package com.academy.auth;

import com.academy.user.UserDto;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class AuthDtos {

    private AuthDtos() {
    }

    public record RegisterRequest(
            @NotBlank @Email @Size(max = 255) String email,
            @NotBlank @Size(min = 8, max = 72, message = "Password must be 8-72 characters") String password,
            @NotBlank @Size(max = 120) String displayName
    ) {
    }

    /**
     * {@code email} accepts either an email address (existing accounts) or a username
     * (accounts created by an administrator). Kept as {@code email} for backwards compatibility.
     */
    public record LoginRequest(
            @NotBlank String email,
            @NotBlank String password
    ) {
    }

    public record ChangePasswordRequest(
            @NotBlank String currentPassword,
            @NotBlank @Size(min = 8, max = 72, message = "Password must be 8-72 characters") String newPassword
    ) {
    }

    public record AuthResponse(String token, String tokenType, Instant expiresAt, UserDto user) {
    }
}
