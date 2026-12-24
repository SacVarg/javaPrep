package com.academy.coding;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SqlExerciseRepository extends JpaRepository<SqlExercise, Long> {
    List<SqlExercise> findAllByOrderBySortOrderAsc();
    Optional<SqlExercise> findBySlug(String slug);
    boolean existsBySlug(String slug);
}
