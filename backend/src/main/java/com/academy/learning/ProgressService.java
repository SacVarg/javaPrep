package com.academy.learning;

import com.academy.coding.CodingProblemRepository;
import com.academy.coding.SqlExerciseRepository;
import com.academy.common.ApiException;
import com.academy.common.enums.EntityType;
import com.academy.common.enums.ProgressStatus;
import com.academy.question.QuestionRepository;
import com.academy.question.QuestionService;
import com.academy.revision.RevisionSchedule;
import com.academy.revision.RevisionScheduleRepository;
import com.academy.revision.SpacedRepetition;
import com.academy.scenario.ProductionScenarioRepository;
import com.academy.systemdesign.SystemDesignProblemRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Optional;

@Service
public class ProgressService {

    public record AttemptCommand(int rating, Integer confidence, String answerText, Integer timeSpentSeconds,
                                 String attemptType) {
    }

    private final UserProgressRepository progressRepository;
    private final UserQuestionAttemptRepository attemptRepository;
    private final RevisionScheduleRepository scheduleRepository;
    private final QuestionRepository questionRepository;
    private final CodingProblemRepository codingProblemRepository;
    private final SystemDesignProblemRepository systemDesignRepository;
    private final ProductionScenarioRepository scenarioRepository;
    private final SqlExerciseRepository sqlExerciseRepository;

    public ProgressService(UserProgressRepository progressRepository, UserQuestionAttemptRepository attemptRepository,
                           RevisionScheduleRepository scheduleRepository, QuestionRepository questionRepository,
                           CodingProblemRepository codingProblemRepository,
                           SystemDesignProblemRepository systemDesignRepository,
                           ProductionScenarioRepository scenarioRepository, SqlExerciseRepository sqlExerciseRepository) {
        this.progressRepository = progressRepository;
        this.attemptRepository = attemptRepository;
        this.scheduleRepository = scheduleRepository;
        this.questionRepository = questionRepository;
        this.codingProblemRepository = codingProblemRepository;
        this.systemDesignRepository = systemDesignRepository;
        this.scenarioRepository = scenarioRepository;
        this.sqlExerciseRepository = sqlExerciseRepository;
    }

    @Transactional
    public ProgressDto recordQuestionAttempt(Long userId, Long questionId, AttemptCommand command) {
        if (command.rating() < 1 || command.rating() > 5) {
            throw ApiException.badRequest("INVALID_RATING", "Rating must be between 1 and 5");
        }
        questionRepository.findByIdAndPublicationStatus(questionId, QuestionService.PUBLISHED)
                .orElseThrow(() -> ApiException.notFound("Question"));
        Instant now = Instant.now();
        UserProgress progress = progressRepository
                .findByUserIdAndEntityTypeAndEntityId(userId, EntityType.QUESTION, questionId)
                .orElseGet(() -> newProgress(userId, EntityType.QUESTION, questionId));

        SpacedRepetition.State state = SpacedRepetition.review(progress.getRepetitions(), progress.getEaseFactor(),
                progress.getIntervalDays(), command.rating(), now);
        boolean correct = command.rating() >= 3;

        progress.setAttemptsCount(progress.getAttemptsCount() + 1);
        if (correct) {
            progress.setCorrectCount(progress.getCorrectCount() + 1);
        }
        progress.setStatus(SpacedRepetition.statusForRating(command.rating()));
        progress.setRepetitions(state.repetitions());
        progress.setEaseFactor(state.easeFactor());
        progress.setIntervalDays(state.intervalDays());
        progress.setLastReviewedAt(now);
        progress.setNextReviewAt(state.nextReviewAt());
        if (command.confidence() != null) {
            progress.setConfidence(clampConfidence(command.confidence()));
        }
        progress = progressRepository.save(progress);

        UserQuestionAttempt attempt = new UserQuestionAttempt();
        attempt.setUserId(userId);
        attempt.setQuestionId(questionId);
        attempt.setAttemptType(normalizeAttemptType(command.attemptType()));
        attempt.setAnswerText(truncate(command.answerText(), 8000));
        attempt.setSelfRating(command.rating());
        attempt.setConfidence(command.confidence() == null ? null : clampConfidence(command.confidence()));
        attempt.setIsCorrect(correct);
        attempt.setTimeSpentSeconds(command.timeSpentSeconds() == null ? null : Math.max(0, Math.min(7200, command.timeSpentSeconds())));
        attempt.setCreatedAt(now);
        attemptRepository.save(attempt);

        reschedule(userId, questionId, state.nextReviewAt(), now);
        return ProgressDto.from(progress);
    }

    private void reschedule(Long userId, Long questionId, Instant nextReviewAt, Instant now) {
        LocalDate today = LocalDate.ofInstant(now, ZoneOffset.UTC);
        // Any due or overdue revision rows for this question are now fulfilled.
        for (RevisionSchedule due : scheduleRepository.findByUserIdAndScheduledDateLessThanEqualAndStatus(
                userId, today, com.academy.common.enums.RevisionStatus.DUE)) {
            if (due.getQuestionId().equals(questionId)) {
                due.setStatus(com.academy.common.enums.RevisionStatus.COMPLETED);
                due.setCompletedAt(now);
                scheduleRepository.save(due);
            }
        }
        LocalDate nextDate = LocalDate.ofInstant(nextReviewAt, ZoneOffset.UTC);
        Optional<RevisionSchedule> existing = scheduleRepository
                .findByUserIdAndQuestionIdAndScheduledDate(userId, questionId, nextDate);
        RevisionSchedule schedule = existing.orElseGet(RevisionSchedule::new);
        schedule.setUserId(userId);
        schedule.setQuestionId(questionId);
        schedule.setScheduledDate(nextDate);
        schedule.setStatus(com.academy.common.enums.RevisionStatus.DUE);
        schedule.setCompletedAt(null);
        schedule.setReason(nextDate.equals(today) ? "SAME_DAY_RETRY" : "SPACED_REPETITION");
        if (schedule.getId() == null) {
            schedule.setCreatedAt(now);
        }
        scheduleRepository.save(schedule);
    }

    @Transactional
    public ProgressDto setStatus(Long userId, EntityType entityType, Long entityId, ProgressStatus status, Integer confidence) {
        ensureEntityExists(entityType, entityId);
        Instant now = Instant.now();
        UserProgress progress = progressRepository.findByUserIdAndEntityTypeAndEntityId(userId, entityType, entityId)
                .orElseGet(() -> newProgress(userId, entityType, entityId));
        progress.setStatus(status);
        if (confidence != null) {
            progress.setConfidence(clampConfidence(confidence));
        }
        if (entityType == EntityType.QUESTION) {
            SpacedRepetition.State state = SpacedRepetition.mark(status, progress.getEaseFactor(), now);
            progress.setRepetitions(state.repetitions());
            progress.setEaseFactor(state.easeFactor());
            progress.setIntervalDays(state.intervalDays());
            progress.setNextReviewAt(state.nextReviewAt());
            if (status != ProgressStatus.NOT_STARTED) {
                progress.setLastReviewedAt(now);
            } else {
                progress.setLastReviewedAt(null);
            }
            progress = progressRepository.save(progress);
            if (state.nextReviewAt() != null) {
                reschedule(userId, entityId, state.nextReviewAt(), now);
            }
        } else {
            progress.setLastReviewedAt(now);
            progress = progressRepository.save(progress);
        }
        return ProgressDto.from(progress);
    }

    @Transactional
    public ProgressDto markCodingAttempt(Long userId, Long problemId, boolean passed) {
        codingProblemRepository.findById(problemId).orElseThrow(() -> ApiException.notFound("Coding problem"));
        Instant now = Instant.now();
        UserProgress progress = progressRepository
                .findByUserIdAndEntityTypeAndEntityId(userId, EntityType.CODING_PROBLEM, problemId)
                .orElseGet(() -> newProgress(userId, EntityType.CODING_PROBLEM, problemId));
        progress.setAttemptsCount(progress.getAttemptsCount() + 1);
        if (passed) {
            progress.setCorrectCount(progress.getCorrectCount() + 1);
            progress.setStatus(ProgressStatus.MASTERED);
        } else if (progress.getStatus() != ProgressStatus.MASTERED) {
            progress.setStatus(ProgressStatus.NEEDS_REVISION);
        }
        progress.setLastReviewedAt(now);
        progress = progressRepository.save(progress);
        return ProgressDto.from(progress);
    }

    @Transactional(readOnly = true)
    public ProgressDto getProgress(Long userId, EntityType entityType, Long entityId) {
        return progressRepository.findByUserIdAndEntityTypeAndEntityId(userId, entityType, entityId)
                .map(ProgressDto::from)
                .orElseGet(() -> ProgressDto.notStarted(entityType, entityId));
    }

    private UserProgress newProgress(Long userId, EntityType entityType, Long entityId) {
        UserProgress progress = new UserProgress();
        progress.setUserId(userId);
        progress.setEntityType(entityType);
        progress.setEntityId(entityId);
        return progress;
    }

    private void ensureEntityExists(EntityType type, Long id) {
        boolean exists = switch (type) {
            case QUESTION -> questionRepository.findByIdAndPublicationStatus(id, QuestionService.PUBLISHED).isPresent();
            case CODING_PROBLEM -> codingProblemRepository.existsById(id);
            case SYSTEM_DESIGN -> systemDesignRepository.existsById(id);
            case SCENARIO -> scenarioRepository.existsById(id);
            case SQL_EXERCISE -> sqlExerciseRepository.existsById(id);
            case RESOURCE -> false;
        };
        if (!exists) {
            throw ApiException.notFound(type.name().toLowerCase().replace('_', ' '));
        }
    }

    private int clampConfidence(int confidence) {
        return Math.max(1, Math.min(5, confidence));
    }

    private String normalizeAttemptType(String value) {
        if (value == null || value.isBlank()) return "SELF_ASSESSMENT";
        String upper = value.trim().toUpperCase();
        return switch (upper) {
            case "MOCK_INTERVIEW", "REVISION" -> upper;
            default -> "SELF_ASSESSMENT";
        };
    }

    private String truncate(String value, int max) {
        if (value == null) return null;
        return value.length() <= max ? value : value.substring(0, max);
    }
}
