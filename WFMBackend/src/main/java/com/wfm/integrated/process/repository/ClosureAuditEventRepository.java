package com.wfm.integrated.process.repository;

import com.wfm.integrated.process.domain.ClosureAuditEventDocument;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ClosureAuditEventRepository extends JpaRepository<ClosureAuditEventDocument, String> {

    List<ClosureAuditEventDocument> findByTaskIdOrderByCreatedAtDesc(String taskId);

    List<ClosureAuditEventDocument> findByWorkOrderIdOrderByCreatedAtDesc(String workOrderId);
}
