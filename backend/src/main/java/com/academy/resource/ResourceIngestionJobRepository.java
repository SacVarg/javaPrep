package com.academy.resource;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ResourceIngestionJobRepository extends JpaRepository<ResourceIngestionJob, Long> {
    List<ResourceIngestionJob> findTop50ByOrderByCreatedAtDesc();
    List<ResourceIngestionJob> findByRequestedByOrderByCreatedAtDesc(Long requestedBy);
    List<ResourceIngestionJob> findByResourceIdOrderByCreatedAtDesc(Long resourceId);
}
