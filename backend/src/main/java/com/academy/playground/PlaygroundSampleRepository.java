package com.academy.playground;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface PlaygroundSampleRepository extends JpaRepository<PlaygroundSample, Long> {
    List<PlaygroundSample> findByExerciseIdOrderBySortOrderAscIdAsc(Long exerciseId);
    void deleteByExerciseId(Long exerciseId);
}
