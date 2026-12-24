package com.academy.interview;

import com.academy.interview.MockInterviewDtos.*;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/mock-interviews")
@RequiredArgsConstructor
@Tag(name = "Mock Interviews")
public class MockInterviewController {

    private final MockInterviewService service;

    @PostMapping
    @Operation(summary = "Start a mock interview (rule-based by default; AI requires a configured provider)")
    public ResponseEntity<MockInterviewDetail> start(@AuthenticationPrincipal User user,
                                                     @Valid @RequestBody StartRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.start(user.getId(), request));
    }

    @GetMapping
    @Operation(summary = "List the current user's mock interviews")
    public List<MockInterviewSummary> list(@AuthenticationPrincipal User user) {
        return service.list(user.getId());
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get the current question, previous answers and scores for a mock interview")
    public MockInterviewDetail detail(@AuthenticationPrincipal User user, @PathVariable Long id) {
        return service.detail(user.getId(), id);
    }

    @PostMapping("/{id}/questions/{mockQuestionId}/answer")
    @Operation(summary = "Submit an answer for evaluation and advance to the next question")
    public SubmitAnswerResponse answer(@AuthenticationPrincipal User user, @PathVariable Long id,
                                       @PathVariable Long mockQuestionId,
                                       @Valid @RequestBody SubmitAnswerRequest request) {
        return service.submitAnswer(user.getId(), id, mockQuestionId, request);
    }

    @PostMapping("/{id}/finish")
    @Operation(summary = "Finish a mock interview early and compute the score from answered questions")
    public MockInterviewDetail finish(@AuthenticationPrincipal User user, @PathVariable Long id) {
        return service.finish(user.getId(), id);
    }
}
