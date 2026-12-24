package com.academy.question;

import com.academy.common.PageResponse;
import com.academy.common.enums.Difficulty;
import com.academy.common.enums.ExperienceLevel;
import com.academy.common.enums.QuestionType;
import com.academy.learning.ProgressDto;
import com.academy.question.QuestionDtos.*;
import com.academy.user.User;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Tag(name = "Curriculum & Questions")
public class QuestionController {

    private final QuestionService questionService;

    @GetMapping("/subjects")
    @Operation(summary = "List subjects with topic, question and progress counts")
    public List<SubjectSummary> subjects(@AuthenticationPrincipal User user) {
        return questionService.getSubjects(user.getId());
    }

    @GetMapping("/subjects/{slug}")
    @Operation(summary = "Get a subject's topic hierarchy with progress")
    public SubjectDetail subject(@AuthenticationPrincipal User user, @PathVariable String slug) {
        return questionService.getSubject(user.getId(), slug);
    }

    @GetMapping("/questions")
    @Operation(summary = "Search and filter the interview question bank")
    public PageResponse<QuestionSummary> questions(
            @AuthenticationPrincipal User user,
            @RequestParam(required = false) String subject,
            @RequestParam(required = false) Long topicId,
            @RequestParam(required = false) Long subtopicId,
            @RequestParam(required = false) Difficulty difficulty,
            @RequestParam(required = false) ExperienceLevel experienceLevel,
            @RequestParam(required = false) QuestionType type,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean bookmarked,
            @RequestParam(required = false) Boolean frequentlyAsked,
            @RequestParam(required = false) Boolean scenario,
            @RequestParam(required = false) String search,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "order") String sort) {
        return questionService.search(user.getId(), subject, topicId, subtopicId, difficulty, experienceLevel, type,
                status, bookmarked, frequentlyAsked, scenario, search, page, size, sort);
    }

    @GetMapping("/questions/{idOrSlug}")
    @Operation(summary = "Get a question with quick, detailed and real-world answers plus user state")
    public QuestionDetail question(@AuthenticationPrincipal User user, @PathVariable String idOrSlug) {
        return questionService.getQuestion(user.getId(), idOrSlug);
    }

    @GetMapping("/questions/{idOrSlug}/adjacent")
    @Operation(summary = "Get previous and next questions in the same subject")
    public AdjacentQuestions adjacent(@PathVariable String idOrSlug) {
        return questionService.getAdjacent(idOrSlug);
    }

    @PostMapping("/questions/{idOrSlug}/attempt")
    @Operation(summary = "Record a self-rated answer attempt and schedule the next revision")
    public ProgressDto attempt(@AuthenticationPrincipal User user, @PathVariable String idOrSlug,
                               @Valid @RequestBody AttemptRequest request) {
        return questionService.recordAttempt(user.getId(), idOrSlug, request);
    }

    @PutMapping("/questions/{idOrSlug}/progress")
    @Operation(summary = "Mark a question as not started, learning, needs revision or mastered")
    public ProgressDto updateProgress(@AuthenticationPrincipal User user, @PathVariable String idOrSlug,
                                      @Valid @RequestBody ProgressUpdateRequest request) {
        return questionService.updateProgress(user.getId(), idOrSlug, request);
    }
}
