package com.academy.ai;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface AiProviderConfigurationRepository extends JpaRepository<AiProviderConfiguration, Long> {
    Optional<AiProviderConfiguration> findFirstByActiveTrueOrderByIdAsc();
    Optional<AiProviderConfiguration> findFirstByOrderByIdAsc();
}
