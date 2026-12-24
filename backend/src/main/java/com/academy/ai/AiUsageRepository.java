package com.academy.ai;

import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;

public interface AiUsageRepository extends JpaRepository<AiUsage, Long> {
    long countByUserIdAndCreatedAtAfter(Long userId, Instant after);
    long countByCreatedAtAfter(Instant after);
}
