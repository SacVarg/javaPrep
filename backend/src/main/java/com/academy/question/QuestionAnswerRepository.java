package com.academy.question;

import com.academy.common.enums.AnswerFormat;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface QuestionAnswerRepository extends JpaRepository<QuestionAnswer, Long> {
    List<QuestionAnswer> findByQuestionId(Long questionId);
    List<QuestionAnswer> findByQuestionIdIn(Collection<Long> questionIds);
    Optional<QuestionAnswer> findByQuestionIdAndAnswerFormat(Long questionId, AnswerFormat answerFormat);
}
