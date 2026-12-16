package com.wfm.integrated.process.repository;

import com.wfm.integrated.process.domain.ProcessInstanceDocument;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProcessInstanceRepository extends JpaRepository<ProcessInstanceDocument, String> {

    List<ProcessInstanceDocument> findByTenantId(String tenantId, Pageable pageable);

    List<ProcessInstanceDocument> findByTenantIdAndStatus(String tenantId, String status, Pageable pageable);

    @Query(
            "SELECT p FROM ProcessInstanceDocument p WHERE p.tenantId = :tenantId"
                    + " AND (p.orderId = :orderId OR p.externalOrderId = :orderId)")
    List<ProcessInstanceDocument> findByOrder(
            @Param("tenantId") String tenantId, @Param("orderId") String orderId);
}
