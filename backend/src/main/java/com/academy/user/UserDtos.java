package com.academy.user;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public final class UserDtos {

    private UserDtos() {
    }

    public record UpdateProfileRequest(
            @NotBlank @Size(max = 120) String displayName,
            @Size(max = 100) String targetRole,
            @Min(0) @Max(60) Integer experienceYears,
            @NotNull @Min(10) @Max(720) Integer dailyGoalMinutes,
            LocalDate targetInterviewDate
    ) {
    }
}
