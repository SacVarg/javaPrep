package com.academy.learning;

import com.academy.common.enums.EntityType;
import com.academy.common.enums.ProgressStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface UserProgressRepository extends JpaRepository<UserProgress, Long> {
    Optional<UserProgress> findByUserIdAndEntityTypeAndEntityId(Long userId, EntityType entityType, Long entityId);
    List<UserProgress> findByUserIdAndEntityType(Long userId, EntityType entityType);
    List<UserProgress> findByUserId(Long userId);
    List<UserProgress> findByUserIdAndEntityTypeAndEntityIdIn(Long userId, EntityType entityType, Collection<Long> entityIds);
    long countByUserIdAndEntityTypeAndStatus(Long userId, EntityType entityType, ProgressStatus status);
    long countByUserIdAndEntityType(Long userId, EntityType entityType);

    @Query("select p from UserProgress p where p.userId = :userId and p.entityType = com.academy.common.enums.EntityType.QUESTION and p.nextReviewAt is not null and p.nextReviewAt <= :now order by p.nextReviewAt asc")
    List<UserProgress> findDueQuestions(@Param("userId") Long userId, @Param("now") Instant now);

    @Query("select p from UserProgress p where p.userId = :userId and p.entityType = com.academy.common.enums.EntityType.QUESTION and p.nextReviewAt is not null and p.nextReviewAt > :now order by p.nextReviewAt asc")
    List<UserProgress> findUpcomingQuestions(@Param("userId") Long userId, @Param("now") Instant now);
}
