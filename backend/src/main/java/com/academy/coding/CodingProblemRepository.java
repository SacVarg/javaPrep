package com.academy.coding;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface CodingProblemRepository extends JpaRepository<CodingProblem, Long>, JpaSpecificationExecutor<CodingProblem> {
    Optional<CodingProblem> findBySlug(String slug);
    boolean existsBySlug(String slug);
    List<CodingProblem> findAllByOrderBySortOrderAsc();
}
