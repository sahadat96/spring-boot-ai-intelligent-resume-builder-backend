package com.opticareer.app.modules.coverletter.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CoverLetterExportJpaRepository extends JpaRepository<CoverLetterExportEntity, UUID> {
    Optional<CoverLetterExportEntity> findByVersionIdAndTemplateCodeAndFormat(UUID versionId, String templateCode, String format);
    Optional<CoverLetterExportEntity> findByIdAndOwnerId(UUID id, UUID ownerId);
}
