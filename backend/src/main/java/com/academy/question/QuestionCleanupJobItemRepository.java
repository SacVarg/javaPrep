package com.academy.question;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QuestionCleanupJobItemRepository extends JpaRepository<QuestionCleanupJobItem, Long> {
    List<QuestionCleanupJobItem> findByJobIdOrderByPositionAsc(Long jobId);
    long countByJobId(Long jobId);
}
