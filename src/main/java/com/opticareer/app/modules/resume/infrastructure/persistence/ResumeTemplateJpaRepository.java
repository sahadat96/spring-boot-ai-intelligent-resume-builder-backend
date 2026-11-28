package com.opticareer.app.modules.resume.infrastructure.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ResumeTemplateJpaRepository extends JpaRepository<ResumeTemplateEntity, String> {
    List<ResumeTemplateEntity> findByActiveTrueOrderBySortOrderAscNameAsc();
}
