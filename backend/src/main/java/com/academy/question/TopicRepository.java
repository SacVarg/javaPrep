package com.academy.question;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TopicRepository extends JpaRepository<Topic, Long> {
    List<Topic> findBySubjectIdOrderBySortOrderAsc(Long subjectId);
    Optional<Topic> findBySubjectIdAndSlug(Long subjectId, String slug);
    List<Topic> findAllByOrderBySubjectIdAscSortOrderAsc();
    long countBySubjectId(Long subjectId);
}
