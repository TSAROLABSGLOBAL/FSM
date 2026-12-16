package com.wfm.integrated.vendor.domain;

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
@Table(name = "technicians")
public class TechnicianDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId = "default";

    private String name;
    private String email;
    private String phone;
    private String address;

    @Column(name = "vendor_id")
    private String vendorId;

    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> skills = new ArrayList<>();

    private String status = "active";

    @Column(name = "experience_years")
    private int experienceYears;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> availability = new HashMap<>();

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> location = new HashMap<>();

    @JdbcTypeCode(SqlTypes.JSON)
    private List<Map<String, Object>> calendar = new ArrayList<>();

    @Column(name = "max_concurrent_tasks")
    private int maxConcurrentTasks = 3;

    @Column(name = "current_task_count")
    private int currentTaskCount;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
