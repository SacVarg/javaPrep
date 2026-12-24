package com.academy.systemdesign;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SystemDesignProblemRepository extends JpaRepository<SystemDesignProblem, Long> {
    List<SystemDesignProblem> findAllByOrderBySortOrderAsc();
    Optional<SystemDesignProblem> findBySlug(String slug);
    boolean existsBySlug(String slug);
}
