package com.wfm.integrated.integration.testresult.repository;

import com.wfm.integrated.integration.testresult.domain.ExternalTestResultDocument;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExternalTestResultRepository extends JpaRepository<ExternalTestResultDocument, String> {

    Optional<ExternalTestResultDocument> findBySourceSystemAndExternalResultId(
            String sourceSystem, String externalResultId);

    boolean existsBySourceSystemAndExternalResultId(String sourceSystem, String externalResultId);

    Optional<ExternalTestResultDocument> findByIdempotencyKey(String idempotencyKey);

    List<ExternalTestResultDocument> findByWorkOrderIdOrderByMeasuredAtDesc(String workOrderId);

    List<ExternalTestResultDocument> findByTaskIdOrderByMeasuredAtDesc(String taskId);

    List<ExternalTestResultDocument> findByLinkStatusOrderByReceivedAtAsc(String linkStatus);
}
