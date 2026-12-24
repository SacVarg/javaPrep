package com.academy.resource;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;
import java.util.Optional;

public interface LearningResourceRepository extends JpaRepository<LearningResource, Long>, JpaSpecificationExecutor<LearningResource> {
    List<LearningResource> findAllByOrderByCreatedAtDesc();
    List<LearningResource> findByPublicationStatusOrderByCreatedAtDesc(String publicationStatus);
    List<LearningResource> findByIngestionJobId(Long ingestionJobId);
    Optional<LearningResource> findByUrl(String url);
    boolean existsByUrl(String url);
}
