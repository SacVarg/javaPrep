package com.academy.interview;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MockInterviewQuestionRepository extends JpaRepository<MockInterviewQuestion, Long> {
    List<MockInterviewQuestion> findByInterviewIdOrderBySequenceAsc(Long interviewId);
    Optional<MockInterviewQuestion> findByIdAndInterviewId(Long id, Long interviewId);
    List<MockInterviewQuestion> findByInterviewIdIn(Collection<Long> interviewIds);
}
