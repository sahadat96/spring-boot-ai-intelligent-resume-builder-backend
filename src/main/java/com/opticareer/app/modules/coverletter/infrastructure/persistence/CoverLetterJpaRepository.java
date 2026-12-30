package com.opticareer.app.modules.coverletter.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CoverLetterJpaRepository extends JpaRepository<CoverLetterEntity, UUID> {
    List<CoverLetterEntity> findByUserIdAndDeletedAtIsNullOrderByUpdatedAtDesc(UUID userId);
    Optional<CoverLetterEntity> findByIdAndUserIdAndDeletedAtIsNull(UUID id, UUID userId);
    long countByUserIdAndDeletedAtIsNull(UUID userId);
}
