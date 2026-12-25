package com.academy.coding;

import com.academy.coding.CodingDtos.*;
import com.academy.common.PageResponse;
import com.academy.common.enums.Difficulty;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/coding")
@RequiredArgsConstructor
@Tag(name = "Programming Practice")
public class CodingController {

    private final CodingService codingService;

    @GetMapping("/problems")
    @Operation(summary = "List coding problems with optional filters")
    public PageResponse<CodingProblemSummary> problems(
            @AuthenticationPrincipal User user,
            @RequestParam(required = false) Difficulty difficulty,
            @RequestParam(required = false) String topic,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "12") int size) {
        return codingService.listProblems(user.getId(), difficulty, topic, status, search, page, size);
    }

    @GetMapping("/topics")
    public List<String> topics() {
        return codingService.topics();
    }

    @GetMapping("/problems/{slug}")
    @Operation(summary = "Get a coding problem. Solutions are returned only when includeSolution=true.")
    public CodingProblemDetail problem(@AuthenticationPrincipal User user, @PathVariable String slug,
                                       @RequestParam(defaultValue = "false") boolean includeSolution) {
        return codingService.getProblem(user.getId(), slug, includeSolution);
    }

    @PostMapping("/problems/{slug}/attempts")
    @Operation(summary = "Record a practice attempt. Code is stored, never executed on the server.")
    public CodingAttemptResult attempt(@AuthenticationPrincipal User user, @PathVariable String slug,
                                       @RequestBody CodingAttemptRequest request) {
        return codingService.recordAttempt(user.getId(), slug, request);
    }

    @PostMapping("/problems/{slug}/run")
    @Operation(summary = "Run Java code against the problem's sample test cases in the isolated sandbox runner")
    public CodingRunResult run(@AuthenticationPrincipal User user, @PathVariable String slug,
                               @RequestBody CodingRunRequest request) {
        return codingService.runProblem(slug, request);
    }
}
