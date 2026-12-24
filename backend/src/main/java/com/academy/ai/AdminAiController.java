package com.academy.ai;

import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/ai/config")
@RequiredArgsConstructor
@Tag(name = "Admin - AI Configuration")
public class AdminAiController {

    private final AiService aiService;

    @GetMapping
    @Operation(summary = "Read non-secret AI provider configuration and availability")
    public AiService.AdminAiConfig get(@AuthenticationPrincipal User user) {
        return aiService.adminConfig();
    }

    @PutMapping
    @Operation(summary = "Update provider URL, model, limits and enablement. API keys are env-only.")
    public AiService.AdminAiConfig update(@AuthenticationPrincipal User user,
                                          @RequestBody AiService.UpdateAiConfigRequest request) {
        return aiService.updateConfig(user.getId(), request);
    }
}
