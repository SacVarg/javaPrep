package com.academy.interview;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface MockInterviewAnswerRepository extends JpaRepository<MockInterviewAnswer, Long> {
    Optional<MockInterviewAnswer> findByMockQuestionId(Long mockQuestionId);
    List<MockInterviewAnswer> findByMockQuestionIdIn(Collection<Long> mockQuestionIds);
}
