package com.academy.user;

import com.academy.common.enums.EntityType;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PersonalNoteRepository extends JpaRepository<PersonalNote, Long> {
    List<PersonalNote> findByUserIdOrderByUpdatedAtDesc(Long userId);
    Optional<PersonalNote> findByUserIdAndEntityTypeAndEntityId(Long userId, EntityType entityType, Long entityId);
    long countByUserId(Long userId);
}
