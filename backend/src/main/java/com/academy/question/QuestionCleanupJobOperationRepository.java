package com.academy.question;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QuestionCleanupJobOperationRepository extends JpaRepository<QuestionCleanupJobOperation, Long> {
    List<QuestionCleanupJobOperation> findByJobIdOrderByOpIndexAsc(Long jobId);
    List<QuestionCleanupJobOperation> findByJobIdAndStatusAndOpTypeOrderByOpIndexAsc(
            Long jobId, String status, String opType, Pageable pageable);
    long countByJobIdAndOpType(Long jobId, String opType);
    long countByJobIdAndStatus(Long jobId, String status);
}
