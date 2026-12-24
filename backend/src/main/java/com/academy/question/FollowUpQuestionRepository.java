package com.academy.question;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface FollowUpQuestionRepository extends JpaRepository<FollowUpQuestion, Long> {
    List<FollowUpQuestion> findByQuestionIdOrderBySortOrderAsc(Long questionId);
    List<FollowUpQuestion> findByQuestionIdInOrderBySortOrderAsc(Collection<Long> questionIds);
    void deleteByQuestionId(Long questionId);
}
