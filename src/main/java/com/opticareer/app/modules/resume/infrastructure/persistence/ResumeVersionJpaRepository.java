package com.opticareer.app.modules.resume.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ResumeVersionJpaRepository extends JpaRepository<ResumeVersionEntity, UUID> {
    List<ResumeVersionEntity> findByResumeIdOrderByNumberDesc(UUID resumeId);
    Optional<ResumeVersionEntity> findFirstByResumeIdOrderByNumberDesc(UUID resumeId);
    Optional<ResumeVersionEntity> findByIdAndResumeId(UUID id, UUID resumeId);
}
