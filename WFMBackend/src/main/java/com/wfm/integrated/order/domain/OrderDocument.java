package com.wfm.integrated.order.domain;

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
@Table(name = "orders")
public class OrderDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "external_id")
    private String externalId;

    private String source;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> payload = new HashMap<>();

    private String status;

    /** Additive FSM lifecycle phase; see {@code OperationalPhase}. */
    @Column(name = "operational_phase")
    private String operationalPhase;

    private String priority;
    private String description;

    @Column(name = "customer_id")
    private String customerId;

    @Column(name = "raw_payload")
    private String rawPayload;

    @Column(name = "payload_type")
    private String payloadType;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> processes = new ArrayList<>();

    @Column(name = "process_instances")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<Map<String, Object>> processInstances = new ArrayList<>();

    @Column(name = "identified_processes")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<Map<String, Object>> identifiedProcesses = new ArrayList<>();

    @Column(name = "identified_tasks")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<Map<String, Object>> identifiedTasks = new ArrayList<>();

    @Column(name = "total_tasks")
    private int totalTasks;

    @Column(name = "completed_tasks")
    private int completedTasks;

    @Column(name = "response_data")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> responseData;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;
}
