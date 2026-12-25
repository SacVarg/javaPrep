package com.academy.question;

import com.academy.question.AdminQuestionDtos.AdminQuestionDetail;
import com.academy.question.AdminQuestionDtos.AdminQuestionSummary;
import com.academy.question.AdminQuestionDtos.QuestionSimilarityCheck;
import com.academy.question.AdminQuestionDtos.QuestionUpdateRequest;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin/questions")
@RequiredArgsConstructor
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "Admin - Question Review")
public class AdminQuestionController {

    private final AdminQuestionService service;

    @GetMapping
    @Operation(summary = "List questions for review, including drafts generated from ingested URLs")
    public List<AdminQuestionSummary> list(@RequestParam(required = false) String status,
                                           @RequestParam(required = false) Long resourceId,
                                           @RequestParam(required = false) Long jobId,
                                           @RequestParam(required = false) String search) {
        return service.list(status, resourceId, jobId, search);
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get the full editable question content")
    public AdminQuestionDetail get(@PathVariable Long id) {
        return service.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Create a question after running similarity and category preflight checks")
    public AdminQuestionDetail create(@AuthenticationPrincipal User admin,
                                      @RequestBody QuestionUpdateRequest request) {
        return service.create(admin.getId(), request);
    }

    @PostMapping("/check-similarity")
    @Operation(summary = "Warn about exact/similar existing questions and suggest a category before saving")
    public QuestionSimilarityCheck checkSimilarity(@RequestParam(required = false) Long excludeId,
                                                   @RequestBody QuestionUpdateRequest request) {
        return service.checkSimilarity(excludeId, request);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Edit a question before or after publishing")
    public AdminQuestionDetail update(@AuthenticationPrincipal User admin, @PathVariable Long id,
                                      @RequestBody QuestionUpdateRequest request) {
        return service.update(admin.getId(), id, request);
    }

    @PostMapping("/{id}/publish")
    @Operation(summary = "Publish a draft question to the learning question bank")
    public AdminQuestionDetail publish(@AuthenticationPrincipal User admin, @PathVariable Long id) {
        return service.setPublicationStatus(admin.getId(), id, "PUBLISHED");
    }

    @PostMapping("/{id}/unpublish")
    @Operation(summary = "Move a published question back to draft")
    public AdminQuestionDetail unpublish(@AuthenticationPrincipal User admin, @PathVariable Long id) {
        return service.setPublicationStatus(admin.getId(), id, "DRAFT");
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(summary = "Delete a question")
    public void delete(@AuthenticationPrincipal User admin, @PathVariable Long id) {
        service.delete(admin.getId(), id);
    }

    @GetMapping("/status-counts")
    @Operation(summary = "Counts of draft and published questions")
    public Map<String, Long> statusCounts() {
        return Map.of("DRAFT", service.list("DRAFT", null, null, null).stream().count(),
                "PUBLISHED", service.list("PUBLISHED", null, null, null).stream().count());
    }
}
