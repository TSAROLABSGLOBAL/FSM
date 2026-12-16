package com.wfm.integrated.manualaudit.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "manual_audit_decisions")
public class ManualAuditDecisionDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "task_id")
    private String taskId;

    @Column(name = "work_order_id")
    private String workOrderId;

    /** approved | rejected | retake_requested */
    private String decision;

    private String reason;

    @Column(name = "ai_decision")
    private String aiDecision;

    @Column(name = "confidence_score")
    private Integer confidenceScore;

    private String actor;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();
}
