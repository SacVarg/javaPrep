package com.academy.user;

import java.time.Instant;
import java.time.LocalDate;

public record UserDto(
        Long id,
        String email,
        String username,
        String displayName,
        String role,
        boolean active,
        String targetRole,
        Integer experienceYears,
        Integer dailyGoalMinutes,
        LocalDate targetInterviewDate,
        Instant createdAt
) {
    public static UserDto from(User user) {
        return new UserDto(user.getId(), user.getEmail(), user.getUsername(), user.getDisplayName(), user.getRole(),
                user.isActive(), user.getTargetRole(), user.getExperienceYears(), user.getDailyGoalMinutes(),
                user.getTargetInterviewDate(), user.getCreatedAt());
    }
}
