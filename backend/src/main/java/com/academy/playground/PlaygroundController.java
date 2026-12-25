package com.academy.playground;

import com.academy.playground.PlaygroundDtos.*;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/playground")
@RequiredArgsConstructor
@Tag(name = "Coding Playground")
public class PlaygroundController {

    private final PlaygroundService service;

    @GetMapping("/exercises")
    @Operation(summary = "List coding playground exercises (Java first, extensible to more languages)")
    public List<PlaygroundExerciseSummary> exercises(@RequestParam(required = false) String language) {
        return service.list(language);
    }

    @GetMapping("/exercises/{slug}")
    @Operation(summary = "Get a playground exercise with starter code, sample I/O, hints and sample solution")
    public PlaygroundExerciseDetail exercise(@PathVariable String slug) {
        return service.get(slug);
    }

    @PostMapping("/run")
    @Operation(summary = "Run code through the separate isolated sandbox runner (never in the main app process)")
    public PlaygroundRunResult run(@AuthenticationPrincipal User user,
                                   @RequestBody PlaygroundRunRequest request) {
        return service.run(user.getId(), request);
    }
}
