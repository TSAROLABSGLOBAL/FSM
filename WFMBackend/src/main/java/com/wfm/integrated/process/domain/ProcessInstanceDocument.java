package com.wfm.integrated.process.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Data
@Entity
@Table(name = "process_instances")
public class ProcessInstanceDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "process_id")
    private String processId;

    @Column(name = "order_id")
    private String orderId;

    @Column(name = "external_order_id")
    private String externalOrderId;

    @Column(name = "input_data")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> inputData = new HashMap<>();

    private String priority = "medium";
    private String status = "pending";

    @Column(name = "current_state")
    private String currentState;

    @Column(name = "execution_id")
    private String executionId;

    @Column(name = "execution_data")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> executionData = new HashMap<>();

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> tasks = new ArrayList<>();

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;
}
