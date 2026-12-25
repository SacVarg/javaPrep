package com.academy.question;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QuestionCleanupJobPairRepository extends JpaRepository<QuestionCleanupJobPair, Long> {
    List<QuestionCleanupJobPair> findByJobIdOrderByPairOrderAsc(Long jobId);
}
