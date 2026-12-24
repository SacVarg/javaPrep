package com.academy.coding;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface CodingTestCaseRepository extends JpaRepository<CodingTestCase, Long> {
    List<CodingTestCase> findByProblemIdOrderBySortOrderAsc(Long problemId);
    List<CodingTestCase> findByProblemIdInOrderBySortOrderAsc(Collection<Long> problemIds);
    void deleteByProblemId(Long problemId);
}
