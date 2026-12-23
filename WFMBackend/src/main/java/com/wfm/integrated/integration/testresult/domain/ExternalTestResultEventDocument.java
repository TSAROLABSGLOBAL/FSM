package com.wfm.integrated.integration.testresult.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Append-only processing and audit history for an {@link ExternalTestResultDocument}. */
@Data
@Entity
@Table(name = "external_test_result_events")
public class ExternalTestResultEventDocument {

    public static final String EVENT_RECEIVED = "received";
    public static final String EVENT_DUPLICATE_RECEIVED = "duplicate_received";
    public static final String EVENT_TASK_ATTACHED = "task_attached";
    public static final String EVENT_DOCUMENT_ATTACHED = "document_attached";
    public static final String EVENT_DOCUMENT_REUSED = "document_reused";
    public static final String EVENT_DOCUMENT_REJECTED = "document_rejected";
    public static final String EVENT_EVIDENCE_UPDATED = "evidence_updated";
    public static final String EVENT_EVIDENCE_ATTACH_FAILED = "evidence_attach_failed";
    public static final String EVENT_BPMN_SIGNAL_ATTEMPTED = "bpmn_signal_attempted";
    public static final String EVENT_BPMN_SIGNAL_SUCCEEDED = "bpmn_signal_succeeded";
    public static final String EVENT_BPMN_SIGNAL_FAILED = "bpmn_signal_failed";
    public static final String EVENT_BPMN_SIGNAL_RETRIED = "bpmn_signal_retried";
    public static final String EVENT_BPMN_SIGNAL_SKIPPED = "bpmn_signal_skipped";

    @Id
    private String id;

    @Column(name = "test_result_id")
    private String testResultId;

    @Column(name = "event_type")
    private String eventType;

    @Column(name = "link_status")
    private String linkStatus;

    @Column(name = "idempotency_key")
    private String idempotencyKey;

    @Column(name = "correlation_id")
    private String correlationId;

    private String message;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> details = new HashMap<>();

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();
}
