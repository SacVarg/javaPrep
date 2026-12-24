package com.academy.systemdesign;

import com.academy.common.enums.Difficulty;
import com.academy.systemdesign.SystemDesignService.Detail;
import com.academy.systemdesign.SystemDesignService.Summary;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/system-design")
@RequiredArgsConstructor
@Tag(name = "System Design")
public class SystemDesignController {

    private final SystemDesignService service;

    @GetMapping
    @Operation(summary = "List high-level and low-level system design exercises")
    public List<Summary> list(@AuthenticationPrincipal User user,
                              @RequestParam(required = false) String category,
                              @RequestParam(required = false) Difficulty difficulty,
                              @RequestParam(required = false) String search,
                              @RequestParam(required = false) String status) {
        return service.list(user.getId(), category, difficulty, search, status);
    }

    @GetMapping("/{slug}")
    @Operation(summary = "Get a full system design exercise with requirements, API, data model, trade-offs and progress")
    public Detail detail(@AuthenticationPrincipal User user, @PathVariable String slug) {
        return service.get(user.getId(), slug);
    }
}
