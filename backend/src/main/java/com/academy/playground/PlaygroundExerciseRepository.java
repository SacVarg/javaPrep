package com.academy.playground;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PlaygroundExerciseRepository extends JpaRepository<PlaygroundExercise, Long> {
    Optional<PlaygroundExercise> findBySlug(String slug);
    List<PlaygroundExercise> findAllByOrderBySortOrderAscIdAsc();
    List<PlaygroundExercise> findByLanguageOrderBySortOrderAscIdAsc(String language);
}
