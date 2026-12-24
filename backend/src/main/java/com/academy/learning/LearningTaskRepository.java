package com.academy.learning;

import com.academy.common.enums.TaskStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;

public interface LearningTaskRepository extends JpaRepository<LearningTask, Long> {
    List<LearningTask> findByPathIdOrderByScheduledDateAscSortOrderAsc(Long pathId);
    List<LearningTask> findByPathIdIn(Collection<Long> pathIds);
    List<LearningTask> findByPathIdAndScheduledDateOrderBySortOrderAsc(Long pathId, LocalDate scheduledDate);
    List<LearningTask> findByPathIdAndStatusAndScheduledDateGreaterThanEqualOrderByScheduledDateAscSortOrderAsc(
            Long pathId, TaskStatus status, LocalDate date);
    long countByPathId(Long pathId);
    long countByPathIdAndStatus(Long pathId, TaskStatus status);
    void deleteByPathIdAndStatusAndScheduledDateGreaterThanEqual(Long pathId, TaskStatus status, LocalDate date);
}
