package com.academy.question;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface QuestionRepository extends JpaRepository<Question, Long>, JpaSpecificationExecutor<Question> {
    Optional<Question> findBySlug(String slug);
    boolean existsBySlug(String slug);
    long countBySubjectId(Long subjectId);
    long countByTopicId(Long topicId);
    long countBySubtopicId(Long subtopicId);
    List<Question> findBySubjectIdOrderBySortOrderAscIdAsc(Long subjectId);
    List<Question> findByIdIn(Collection<Long> ids);
    List<Question> findBySlugIn(Collection<String> slugs);

    @Query("select q from Question q where q.subjectId = :subjectId and (q.sortOrder > :sortOrder or (q.sortOrder = :sortOrder and q.id > :id)) order by q.sortOrder asc, q.id asc")
    List<Question> findNextInSubject(@Param("subjectId") Long subjectId, @Param("sortOrder") int sortOrder,
                                     @Param("id") Long id, Pageable pageable);

    @Query("select q from Question q where q.subjectId = :subjectId and (q.sortOrder < :sortOrder or (q.sortOrder = :sortOrder and q.id < :id)) order by q.sortOrder desc, q.id desc")
    List<Question> findPreviousInSubject(@Param("subjectId") Long subjectId, @Param("sortOrder") int sortOrder,
                                         @Param("id") Long id, Pageable pageable);

    @Query(value = "SELECT * FROM questions WHERE subject_id IN (:subjectIds) ORDER BY random() LIMIT :limit", nativeQuery = true)
    List<Question> findRandomBySubjectIds(@Param("subjectIds") Collection<Long> subjectIds, @Param("limit") int limit);

    @Query(value = "SELECT * FROM questions WHERE subject_id IN (:subjectIds) AND question_type IN (:types) ORDER BY random() LIMIT :limit", nativeQuery = true)
    List<Question> findRandomBySubjectIdsAndTypes(@Param("subjectIds") Collection<Long> subjectIds,
                                                  @Param("types") Collection<String> types, @Param("limit") int limit);
}
