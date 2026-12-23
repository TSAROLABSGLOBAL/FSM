package com.wfm.integrated.process.repository;

import com.wfm.integrated.process.domain.TaskInstanceDocument;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface TaskInstanceRepository extends JpaRepository<TaskInstanceDocument, String> {

    List<TaskInstanceDocument> findByProcessInstanceIdAndTenantId(String processInstanceId, String tenantId);

    List<TaskInstanceDocument> findByTenantId(String tenantId, Pageable pageable);

    List<TaskInstanceDocument> findByTenantIdAndStatus(String tenantId, String status, Pageable pageable);

    List<TaskInstanceDocument> findByTenantIdAndAssignedTechnicianId(String tenantId, String technicianId);

    List<TaskInstanceDocument> findByOrderIdAndTenantId(String orderId, String tenantId);

    List<TaskInstanceDocument> findByOrderId(String orderId);

    List<TaskInstanceDocument> findByTenantIdAndOperationalPhase(
            String tenantId, String operationalPhase);

    List<TaskInstanceDocument> findByOrderIdAndNameIgnoreCase(String orderId, String name);

    List<TaskInstanceDocument> findByOrderIdAndTaskDefinitionId(String orderId, String taskDefinitionId);

    /** Loads the task holding a row lock until the surrounding transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM TaskInstanceDocument t WHERE t.id = :id")
    Optional<TaskInstanceDocument> findByIdForUpdate(@Param("id") String id);

    @Query(
            "SELECT t FROM TaskInstanceDocument t WHERE t.tenantId = :tenantId"
                    + " AND t.assignedTechnicianId IS NULL"
                    + " AND t.status IN ('pending', 'ready', 'created', 'unassigned')")
    List<TaskInstanceDocument> findUnassigned(@Param("tenantId") String tenantId);
}
