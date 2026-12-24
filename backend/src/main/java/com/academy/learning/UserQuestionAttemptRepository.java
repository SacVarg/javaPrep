package com.academy.learning;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;

public interface UserQuestionAttemptRepository extends JpaRepository<UserQuestionAttempt, Long> {
    List<UserQuestionAttempt> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<UserQuestionAttempt> findByUserIdAndCreatedAtAfterOrderByCreatedAtAsc(Long userId, Instant after);
    long countByUserId(Long userId);
    long countByUserIdAndQuestionIdAndIsCorrectTrue(Long userId, Long questionId);
}
