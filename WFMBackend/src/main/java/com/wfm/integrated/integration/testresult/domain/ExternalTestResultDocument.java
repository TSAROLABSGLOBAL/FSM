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

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
