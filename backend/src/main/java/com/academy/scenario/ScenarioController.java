package com.academy.scenario;

import com.academy.common.PageResponse;
import com.academy.common.enums.Difficulty;
import com.academy.scenario.ScenarioService.Detail;
import com.academy.scenario.ScenarioService.Summary;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/scenarios")
@RequiredArgsConstructor
@Tag(name = "Production Scenarios")
public class ScenarioController {

    private final ScenarioService service;

    @GetMapping
    @Operation(summary = "Search production troubleshooting scenarios")
    public PageResponse<Summary> list(@AuthenticationPrincipal User user,
                                      @RequestParam(required = false) String category,
                                      @RequestParam(required = false) Difficulty difficulty,
                                      @RequestParam(required = false) String search,
                                      @RequestParam(required = false) String status,
                                      @RequestParam(defaultValue = "0") int page,
                                      @RequestParam(defaultValue = "12") int size) {
        return service.list(user.getId(), category, difficulty, search, status, page, size);
    }

    @GetMapping("/{slug}")
    @Operation(summary = "Get the full troubleshooting playbook and interview-ready answer")
    public Detail detail(@AuthenticationPrincipal User user, @PathVariable String slug) {
        return service.get(user.getId(), slug);
    }
}
