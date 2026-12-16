package com.wfm.integrated.manualaudit.repository;

import com.wfm.integrated.manualaudit.domain.ManualAuditDecisionDocument;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ManualAuditDecisionRepository
        extends JpaRepository<ManualAuditDecisionDocument, String> {

    List<ManualAuditDecisionDocument> findByTaskIdOrderByCreatedAtDesc(String taskId);

    List<ManualAuditDecisionDocument> findByTenantIdOrderByCreatedAtDesc(String tenantId);
}
