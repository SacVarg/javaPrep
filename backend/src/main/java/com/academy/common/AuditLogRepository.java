package com.academy.common;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    @Query("select a from AuditLog a where a.action in :actions order by a.createdAt desc, a.id desc")
    List<AuditLog> findAuditHistory(@Param("actions") Collection<String> actions, Pageable pageable);
}
