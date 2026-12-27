package com.academy.question;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AnswerConsolidationItemRepository extends JpaRepository<AnswerConsolidationItem, Long> {
    List<AnswerConsolidationItem> findByRunIdOrderByQuestionIdAsc(Long runId);
}
