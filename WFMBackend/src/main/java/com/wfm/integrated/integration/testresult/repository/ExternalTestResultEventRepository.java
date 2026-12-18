package com.wfm.integrated.integration.testresult.repository;

import com.wfm.integrated.integration.testresult.domain.ExternalTestResultEventDocument;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExternalTestResultEventRepository extends JpaRepository<ExternalTestResultEventDocument, String> {

    List<ExternalTestResultEventDocument> findByTestResultIdOrderByCreatedAtAsc(String testResultId);

    List<ExternalTestResultEventDocument> findByCorrelationIdOrderByCreatedAtAsc(String correlationId);

    long countByTestResultIdAndEventType(String testResultId, String eventType);
}
