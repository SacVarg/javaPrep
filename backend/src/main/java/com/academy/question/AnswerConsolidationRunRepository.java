package com.academy.question;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AnswerConsolidationRunRepository extends JpaRepository<AnswerConsolidationRun, Long> {
    List<AnswerConsolidationRun> findAllByOrderByCreatedAtDescIdDesc();
}
