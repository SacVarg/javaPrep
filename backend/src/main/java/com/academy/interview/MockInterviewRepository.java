package com.academy.interview;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface MockInterviewRepository extends JpaRepository<MockInterview, Long> {
    List<MockInterview> findByUserIdOrderByCreatedAtDesc(Long userId);
    Optional<MockInterview> findByIdAndUserId(Long id, Long userId);
    long countByUserId(Long userId);
    List<MockInterview> findByUserIdAndStatusAndCompletedAtAfter(Long userId, String status, Instant after);
}
