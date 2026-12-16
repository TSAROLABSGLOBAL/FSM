package com.wfm.integrated.scheduler.domain;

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
@Table(name = "analysts")
public class AnalystDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    private String name;
    private String email;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> skills = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> availability = new HashMap<>();

    private String status = "active";

    @Column(name = "max_concurrent_jobs")
    private int maxConcurrentJobs = 5;

    @Column(name = "current_job_count")
    private int currentJobCount;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<Map<String, Object>> schedule = new ArrayList<>();

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "updated_by")
    private String updatedBy;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
