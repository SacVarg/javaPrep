package com.academy.user;

import com.academy.common.enums.EntityType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface BookmarkRepository extends JpaRepository<Bookmark, Long> {
    List<Bookmark> findByUserIdOrderByCreatedAtDesc(Long userId);
    List<Bookmark> findByUserIdAndEntityTypeOrderByCreatedAtDesc(Long userId, EntityType entityType);
    Optional<Bookmark> findByUserIdAndEntityTypeAndEntityId(Long userId, EntityType entityType, Long entityId);
    boolean existsByUserIdAndEntityTypeAndEntityId(Long userId, EntityType entityType, Long entityId);
    long countByUserId(Long userId);
}
