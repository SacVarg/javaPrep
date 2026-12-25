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
    @Query("select q from Question q where q.slug = :slug and q.publicationStatus = :publicationStatus and q.archivedAt is null")
    Optional<Question> findBySlugAndPublicationStatus(@Param("slug") String slug,
                                                      @Param("publicationStatus") String publicationStatus);

    @Query("select q from Question q where q.id = :id and q.publicationStatus = :publicationStatus and q.archivedAt is null")
    Optional<Question> findByIdAndPublicationStatus(@Param("id") Long id,
                                                    @Param("publicationStatus") String publicationStatus);

    Optional<Question> findBySlugAndArchivedAtIsNull(String slug);
    boolean existsBySlug(String slug);
    @Query("select count(q) from Question q where q.subjectId = :subjectId and q.archivedAt is null")
    long countBySubjectId(@Param("subjectId") Long subjectId);

    @Query("select count(q) from Question q where q.topicId = :topicId and q.archivedAt is null")
    long countByTopicId(@Param("topicId") Long topicId);

    @Query("select count(q) from Question q where q.subtopicId = :subtopicId and q.archivedAt is null")
    long countBySubtopicId(@Param("subtopicId") Long subtopicId);

    @Query("select count(q) from Question q where q.publicationStatus = :publicationStatus and q.archivedAt is null")
    long countByPublicationStatus(@Param("publicationStatus") String publicationStatus);

    @Query("select q from Question q where q.publicationStatus = :publicationStatus and q.archivedAt is null")
    List<Question> findByPublicationStatus(@Param("publicationStatus") String publicationStatus);

    @Query("select q from Question q where q.publicationStatus = :publicationStatus and q.archivedAt is null "
            + "order by q.sortOrder asc, q.id asc")
    List<Question> findByPublicationStatusOrderBySortOrderAscIdAsc(@Param("publicationStatus") String publicationStatus);

    @Query("select q from Question q where q.subjectId = :subjectId and q.archivedAt is null "
            + "order by q.sortOrder asc, q.id asc")
    List<Question> findBySubjectIdOrderBySortOrderAscIdAsc(@Param("subjectId") Long subjectId);

    @Query("select q from Question q where q.subjectId = :subjectId and q.publicationStatus = :publicationStatus "
            + "and q.archivedAt is null order by q.sortOrder asc, q.id asc")
    List<Question> findBySubjectIdAndPublicationStatusOrderBySortOrderAscIdAsc(
            @Param("subjectId") Long subjectId, @Param("publicationStatus") String publicationStatus);

    @Query("select q from Question q where q.archivedAt is not null order by q.archivedAt desc, q.id desc")
    List<Question> findArchived();

    @Query("select q from Question q where q.archivedAt is null and q.id > :afterId order by q.id asc")
    List<Question> findActiveAfterId(@Param("afterId") Long afterId, Pageable pageable);

    @Query("select count(q) from Question q where q.archivedAt is null")
    long countActive();
    List<Question> findByIdIn(Collection<Long> ids);
    List<Question> findBySlugIn(Collection<String> slugs);
    List<Question> findByIngestionJobId(Long ingestionJobId);
    List<Question> findBySourceResourceId(Long sourceResourceId);
    void deleteBySourceResourceId(Long sourceResourceId);
    void deleteByIngestionJobId(Long ingestionJobId);

    @Query("select q from Question q where q.subjectId = :subjectId and q.publicationStatus = 'PUBLISHED' "
            + "and q.archivedAt is null "
            + "and (q.sortOrder > :sortOrder or (q.sortOrder = :sortOrder and q.id > :id)) order by q.sortOrder asc, q.id asc")
    List<Question> findNextInSubject(@Param("subjectId") Long subjectId, @Param("sortOrder") int sortOrder,
                                     @Param("id") Long id, Pageable pageable);

    @Query("select q from Question q where q.subjectId = :subjectId and q.publicationStatus = 'PUBLISHED' "
            + "and q.archivedAt is null "
            + "and (q.sortOrder < :sortOrder or (q.sortOrder = :sortOrder and q.id < :id)) order by q.sortOrder desc, q.id desc")
    List<Question> findPreviousInSubject(@Param("subjectId") Long subjectId, @Param("sortOrder") int sortOrder,
                                         @Param("id") Long id, Pageable pageable);

    @Query(value = "SELECT * FROM questions WHERE publication_status = 'PUBLISHED' AND archived_at IS NULL AND subject_id IN (:subjectIds) ORDER BY random() LIMIT :limit", nativeQuery = true)
    List<Question> findRandomBySubjectIds(@Param("subjectIds") Collection<Long> subjectIds, @Param("limit") int limit);

    @Query(value = "SELECT * FROM questions WHERE publication_status = 'PUBLISHED' AND archived_at IS NULL AND subject_id IN (:subjectIds) AND question_type IN (:types) ORDER BY random() LIMIT :limit", nativeQuery = true)
    List<Question> findRandomBySubjectIdsAndTypes(@Param("subjectIds") Collection<Long> subjectIds,
                                                  @Param("types") Collection<String> types, @Param("limit") int limit);
}
