package com.academy.question;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SubtopicRepository extends JpaRepository<Subtopic, Long> {
    List<Subtopic> findByTopicIdOrderBySortOrderAsc(Long topicId);
    Optional<Subtopic> findByTopicIdAndSlug(Long topicId, String slug);
    List<Subtopic> findByTopicIdInOrderBySortOrderAsc(List<Long> topicIds);
}
