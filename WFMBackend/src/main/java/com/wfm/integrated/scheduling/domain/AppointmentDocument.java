package com.wfm.integrated.scheduling.domain;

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
@Table(name = "scheduling_appointments")
public class AppointmentDocument {

    @Id
    private String id;

    @Column(name = "service_location")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> serviceLocation = new HashMap<>();

    @Column(name = "window_data")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> window = new HashMap<>();

    @Column(name = "required_skills")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> requiredSkills = new ArrayList<>();

    @Column(name = "duration_minutes")
    private int durationMinutes = 60;

    private String state = "PENDING";

    @Column(name = "created_by")
    private String createdBy;

    @Column(name = "assigned_technician_id")
    private String assignedTechnicianId;

    @Column(name = "assigned_by")
    private String assignedBy;

    @Column(name = "assigned_at")
    private String assignedAt;

    private boolean manual;

    @Column(name = "cancellation_reason")
    private String cancellationReason;

    @Column(name = "cancelled_at")
    private String cancelledAt;

    @Column(name = "cancelled_by")
    private String cancelledBy;

    @Column(name = "unassigned_at")
    private String unassignedAt;

    @Column(name = "unassigned_by")
    private String unassignedBy;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();
}
