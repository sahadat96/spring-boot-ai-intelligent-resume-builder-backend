package com.opticareer.app.modules.coverletter.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CoverLetterVersionJpaRepository extends JpaRepository<CoverLetterVersionEntity, UUID> {
    List<CoverLetterVersionEntity> findByCoverLetterIdOrderByNumberDesc(UUID coverLetterId);
    Optional<CoverLetterVersionEntity> findTopByCoverLetterIdOrderByNumberDesc(UUID coverLetterId);
}
