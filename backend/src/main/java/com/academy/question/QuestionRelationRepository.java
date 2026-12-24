package com.academy.question;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface QuestionRelationRepository extends JpaRepository<QuestionRelation, QuestionRelation.QuestionRelationId> {
    List<QuestionRelation> findByQuestionId(Long questionId);
    List<QuestionRelation> findByQuestionIdIn(Collection<Long> questionIds);

    @Query("select r from QuestionRelation r where r.questionId = :id or r.relatedQuestionId = :id")
    List<QuestionRelation> findAllTouching(@Param("id") Long questionId);
}
