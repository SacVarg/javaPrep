package com.academy.user;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

public final class AdminUserDtos {

    private AdminUserDtos() {
    }

    public record AdminUserView(
            Long id, String username, String email, String displayName, String role, boolean active,
            Instant createdAt, Instant updatedAt
    ) {
        public static AdminUserView from(User user) {
            return new AdminUserView(user.getId(), user.getUsername(), user.getEmail(), user.getDisplayName(),
                    user.getRole(), user.isActive(), user.getCreatedAt(), user.getUpdatedAt());
        }
    }

    public record CreateUserRequest(
            @NotBlank @Size(min = 3, max = 50) String username,
            @NotBlank @Size(min = 8, max = 72, message = "Password must be 8-72 characters") String password,
            @Size(max = 120) String displayName,
            @Email @Size(max = 255) String email
    ) {
    }

    public record UpdateActiveRequest(@NotNull Boolean active) {
    }

    public record ResetPasswordRequest(
            @NotBlank @Size(min = 8, max = 72, message = "Password must be 8-72 characters") String newPassword
    ) {
    }
}
