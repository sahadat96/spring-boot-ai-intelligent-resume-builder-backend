package com.opticareer.app.modules.resume.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ResumeExportJpaRepository extends JpaRepository<ResumeExportEntity, UUID> {
    Optional<ResumeExportEntity> findByVersionIdAndTemplateCodeAndFormat(
        UUID versionId, String templateCode, String format
    );
    Optional<ResumeExportEntity> findByIdAndOwnerIdAndResumeId(UUID id, UUID ownerId, UUID resumeId);
    List<ResumeExportEntity> findByOwnerIdAndResumeIdOrderByCreatedAtDesc(UUID ownerId, UUID resumeId);
}
