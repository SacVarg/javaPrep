package com.academy.question;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface QuestionCleanupRunRepository extends JpaRepository<QuestionCleanupRun, Long> {
    List<QuestionCleanupRun> findAllByOrderByCreatedAtDescIdDesc();
}
