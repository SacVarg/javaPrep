package com.academy.coding;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CodingAttemptRepository extends JpaRepository<CodingAttempt, Long> {
    List<CodingAttempt> findByUserIdOrderByCreatedAtDesc(Long userId);
    long countByUserId(Long userId);
    long countByUserIdAndSelfReportedPassedTrue(Long userId);
    boolean existsByProblemId(Long problemId);
}
