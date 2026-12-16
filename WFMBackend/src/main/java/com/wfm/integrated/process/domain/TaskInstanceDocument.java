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
@Table(name = "task_instances")
public class TaskInstanceDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "task_definition_id")
    private String taskDefinitionId;

    @Column(name = "process_instance_id")
    private String processInstanceId;

    @Column(name = "bpmn_task_id")
    private String bpmnTaskId;

    private String name;

    @Column(name = "task_type")
    private String taskType;

    @Column(name = "input_data")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> inputData = new HashMap<>();

    @Column(name = "required_skills")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> requiredSkills = new ArrayList<>();

    @Column(name = "estimated_duration_minutes")
    private int estimatedDurationMinutes = 60;

    private String priority = "medium";
    private String status = "pending";

    /** Additive FSM lifecycle phase; see {@code OperationalPhase}. */
    @Column(name = "operational_phase")
    private String operationalPhase = "planning_pending";

    @Column(name = "assigned_technician_id")
    private String assignedTechnicianId;

    @Column(name = "assigned_lead_id")
    private String assignedLeadId;

    @Column(name = "scheduled_start")
    private Instant scheduledStart;

    @Column(name = "scheduled_end")
    private Instant scheduledEnd;

    @Column(name = "actual_start")
    private Instant actualStart;

    @Column(name = "actual_end")
    private Instant actualEnd;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> location;

    @Column(name = "output_data")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> outputData = new HashMap<>();

    private String notes;

    @Column(name = "error_message")
    private String errorMessage;

    @Column(name = "order_id")
    private String orderId;

    @Column(name = "process_definition_key")
    private String processDefinitionKey;

    @Column(name = "travel_time_minutes")
    private Integer travelTimeMinutes;

    @Column(name = "attempt_count")
    private int attemptCount = 1;

    @Column(name = "assignment_score")
    private Double assignmentScore;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
