package com.opticareer.app.modules.coverletter.infrastructure.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CoverLetterTemplateJpaRepository extends JpaRepository<CoverLetterTemplateEntity, String> {
    List<CoverLetterTemplateEntity> findByActiveTrueOrderBySortOrderAscNameAsc();
}
