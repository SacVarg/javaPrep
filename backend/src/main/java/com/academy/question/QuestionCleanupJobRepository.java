package com.academy.question;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface QuestionCleanupJobRepository extends JpaRepository<QuestionCleanupJob, Long> {
    Optional<QuestionCleanupJob> findTopByOrderByIdDesc();
    List<QuestionCleanupJob> findAllByOrderByIdDesc();
    List<QuestionCleanupJob> findByStatusInOrderByIdAsc(List<String> statuses);
    boolean existsByStatus(String status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from QuestionCleanupJob j where j.id = :id")
    Optional<QuestionCleanupJob> findByIdForUpdate(@Param("id") Long id);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("update QuestionCleanupJob j set j.leaseOwner = :owner, j.leaseUntil = :until, j.updatedAt = :now "
            + "where j.id = :id and (j.leaseUntil is null or j.leaseUntil < :now) "
            + "and (j.status in ('QUEUED', 'ANALYZING', 'ANALYSIS_COMPLETED', 'APPLYING') "
            + "or (j.status = 'INTERRUPTED' and j.autoResume = true))")
    int claim(@Param("id") Long id, @Param("owner") String owner,
              @Param("until") Instant until, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("update QuestionCleanupJob j set j.leaseOwner = null, j.leaseUntil = null, j.updatedAt = :now "
            + "where j.id = :id and j.leaseOwner = :owner")
    int release(@Param("id") Long id, @Param("owner") String owner, @Param("now") Instant now);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Transactional
    @Query("update QuestionCleanupJob j set j.status = 'INTERRUPTED', j.autoResume = true, "
            + "j.lastError = :message, j.leaseOwner = null, j.leaseUntil = null, j.updatedAt = :now "
            + "where j.status in ('ANALYZING', 'APPLYING') "
            + "and j.leaseUntil is not null and j.leaseUntil < :now")
    int recoverStaleJobs(@Param("message") String message, @Param("now") Instant now);
}
