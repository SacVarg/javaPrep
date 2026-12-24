package com.academy.learning;

import com.academy.common.enums.EntityType;
import com.academy.common.enums.ProgressStatus;
import com.academy.user.User;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/progress")
@RequiredArgsConstructor
public class ProgressController {

    public record ProgressUpdateRequest(@NotNull EntityType entityType, @NotNull Long entityId,
                                        @NotNull ProgressStatus status, @Min(1) @Max(5) Integer confidence) {
    }

    private final ProgressService progressService;

    @PutMapping
    public ProgressDto update(@AuthenticationPrincipal User user, @Valid @RequestBody ProgressUpdateRequest request) {
        return progressService.setStatus(user.getId(), request.entityType(), request.entityId(), request.status(),
                request.confidence());
    }
}
