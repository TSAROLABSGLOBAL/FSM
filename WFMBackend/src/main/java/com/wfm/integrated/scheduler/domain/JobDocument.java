package com.wfm.integrated.scheduler.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Data
@Entity
@Table(name = "jobs")
public class JobDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    private String name;
    private String description;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> tasks = new ArrayList<>();

    private String priority = "medium";

    @Column(name = "sla_hours")
    private int slaHours = 24;

    private String status = "pending";

    @Column(name = "scheduled_start")
    private Instant scheduledStart;

    @Column(name = "scheduled_end")
    private Instant scheduledEnd;

    @Column(name = "assigned_analyst")
    private String assignedAnalyst;

    @Column(name = "order_id")
    private String orderId;

    @Column(name = "scheduling_strategy")
    private String schedulingStrategy = "skill_based";

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
