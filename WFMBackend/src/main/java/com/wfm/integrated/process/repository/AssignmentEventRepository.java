package com.wfm.integrated.process.repository;

import com.wfm.integrated.process.domain.AssignmentEventDocument;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AssignmentEventRepository extends JpaRepository<AssignmentEventDocument, String> {

    List<AssignmentEventDocument> findByTaskIdAndTenantIdOrderByCreatedAtDesc(
            String taskId, String tenantId);
}
