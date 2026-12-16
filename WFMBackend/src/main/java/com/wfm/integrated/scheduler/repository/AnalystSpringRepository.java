package com.wfm.integrated.scheduler.repository;

import com.wfm.integrated.scheduler.domain.AnalystDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

interface AnalystSpringRepository extends JpaRepository<AnalystDocument, String> {

    Optional<AnalystDocument> findByEmailAndTenantId(String email, String tenantId);

    List<AnalystDocument> findByTenantId(String tenantId, Pageable pageable);
}
