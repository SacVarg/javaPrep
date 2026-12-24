package com.academy.scenario;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface ProductionScenarioRepository extends JpaRepository<ProductionScenario, Long>, JpaSpecificationExecutor<ProductionScenario> {
    List<ProductionScenario> findAllByOrderBySortOrderAsc();
    Optional<ProductionScenario> findBySlug(String slug);
    boolean existsBySlug(String slug);
}
