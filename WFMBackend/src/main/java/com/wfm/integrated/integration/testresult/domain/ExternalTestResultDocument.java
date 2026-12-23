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

/**
 * A result submitted by an external test system. {@code (sourceSystem, externalResultId)} is unique,
 * so a resubmission resolves to the existing row; {@code status} is the test outcome
 * ({@code passed|failed|error}) and {@code linkStatus} the intake classification.
 */
@Data
@Entity
@Table(name = "external_test_results")
public class ExternalTestResultDocument {

    public static final String EVIDENCE_PENDING = "pending";
    public static final String EVIDENCE_ATTACHED = "attached";
    public static final String EVIDENCE_FAILED = "failed";

    public static final String DOCUMENT_NONE = "none";
    public static final String DOCUMENT_ATTACHED = "attached";
    public static final String DOCUMENT_REUSED = "reused";
    public static final String DOCUMENT_REJECTED = "rejected";
    public static final String DOCUMENT_FAILED = "failed";

    @Id
    private String id;

    @Column(name = "external_result_id")
    private String externalResultId;

    @Column(name = "source_system")
    private String sourceSystem;

    @Column(name = "work_order_id")
    private String workOrderId;

    @Column(name = "external_order_id")
    private String externalOrderId;

    @Column(name = "task_id")
    private String taskId;

    @Column(name = "test_type")
    private String testType;

    @Column(name = "task_definition_id")
    private String taskDefinitionId;

    @Column(name = "evidence_slot")
    private String evidenceSlot;

    private String status;

    @Column(name = "link_status")
    private String linkStatus;

    @Column(name = "measured_at")
    private Instant measuredAt;

    @Column(name = "received_at")
    private Instant receivedAt;

    @Column(name = "result_payload")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> resultPayload = new HashMap<>();

    @Column(name = "idempotency_key")
    private String idempotencyKey;

    @Column(name = "correlation_id")
    private String correlationId;

    /** {@code pending|attached|failed}: whether the result is in its task's evidence. */
    @Column(name = "evidence_status")
    private String evidenceStatus = EVIDENCE_PENDING;

    /** {@code none|attached|reused|rejected|failed}; null until evidence processing runs. */
    @Column(name = "document_status")
    private String documentStatus;

    /** {@code task_documents.id} of the report, when one was attached or reused. */
    @Column(name = "document_id")
    private String documentId;

    @Column(name = "document_sha256")
    private String documentSha256;

    @Column(name = "evidence_error")
    private String evidenceError;

    @Column(name = "evidence_updated_at")
    private Instant evidenceUpdatedAt;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
