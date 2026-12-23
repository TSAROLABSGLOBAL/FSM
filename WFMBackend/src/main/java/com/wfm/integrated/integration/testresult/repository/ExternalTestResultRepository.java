package com.wfm.integrated.integration.testresult.repository;

import com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ExternalTestResultRepository extends JpaRepository<ExternalTestResultDocument, String> {

    Optional<ExternalTestResultDocument> findBySourceSystemAndExternalResultId(
            String sourceSystem, String externalResultId);

    boolean existsBySourceSystemAndExternalResultId(String sourceSystem, String externalResultId);

    Optional<ExternalTestResultDocument> findByIdempotencyKey(String idempotencyKey);

    /** Loads the result holding a row lock until the surrounding transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT r FROM ExternalTestResultDocument r WHERE r.id = :id")
    Optional<ExternalTestResultDocument> findByIdForUpdate(@Param("id") String id);

    List<ExternalTestResultDocument> findByWorkOrderIdOrderByMeasuredAtDesc(String workOrderId);

    List<ExternalTestResultDocument> findByTaskIdOrderByMeasuredAtDesc(String taskId);

    Optional<ExternalTestResultDocument> findFirstByTaskIdOrderByMeasuredAtDescReceivedAtDesc(String taskId);

    List<ExternalTestResultDocument> findByLinkStatusOrderByReceivedAtAsc(String linkStatus);

    List<ExternalTestResultDocument> findByWorkOrderIdAndTaskDefinitionIdAndLinkStatusOrderByMeasuredAtAsc(
            String workOrderId, String taskDefinitionId, String linkStatus);

    List<ExternalTestResultDocument> findByWorkOrderIdAndLinkStatusOrderByMeasuredAtAsc(
            String workOrderId, String linkStatus);

    /** Another result on the task whose report, identified by content hash, is already stored. */
    Optional<ExternalTestResultDocument> findFirstByTaskIdAndDocumentSha256AndDocumentIdIsNotNullAndIdNot(
            String taskId, String documentSha256, String id);

    /** Links a {@code pending_task} result to a task; returns 0 when another caller linked it first. */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE ExternalTestResultDocument r SET r.taskId = :taskId, r.taskDefinitionId = :taskDefinitionId,"
            + " r.linkStatus = :linkStatus, r.updatedAt = :updatedAt"
            + " WHERE r.id = :id AND r.linkStatus = 'pending_task'")
    int attachPendingToTask(
            @Param("id") String id,
            @Param("taskId") String taskId,
            @Param("taskDefinitionId") String taskDefinitionId,
            @Param("linkStatus") String linkStatus,
            @Param("updatedAt") Instant updatedAt);
}
