package com.opticareer.app.modules.resume.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ResumeJpaRepository extends JpaRepository<ResumeEntity, UUID> {
    List<ResumeEntity> findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(UUID userId);
    Optional<ResumeEntity> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);
    void deleteByUserId(UUID userId);
}
