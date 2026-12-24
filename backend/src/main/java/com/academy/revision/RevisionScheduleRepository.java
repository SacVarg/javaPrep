package com.academy.revision;

import com.academy.common.enums.RevisionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface RevisionScheduleRepository extends JpaRepository<RevisionSchedule, Long> {
    Optional<RevisionSchedule> findByUserIdAndQuestionIdAndScheduledDate(Long userId, Long questionId, LocalDate scheduledDate);
    List<RevisionSchedule> findByUserIdAndScheduledDateAndStatus(Long userId, LocalDate scheduledDate, RevisionStatus status);
    List<RevisionSchedule> findByUserIdAndScheduledDateBetweenOrderByScheduledDateAsc(Long userId, LocalDate from, LocalDate to);
    List<RevisionSchedule> findByUserIdAndScheduledDateLessThanEqualAndStatus(Long userId, LocalDate date, RevisionStatus status);
    long countByUserIdAndStatus(Long userId, RevisionStatus status);
}
