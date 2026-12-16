package com.wfm.integrated.agent.domain;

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

@Data
@Entity
@Table(name = "scheduling_telemetry")
public class SchedulingTelemetryDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId = "default";

    @Column(name = "entity_type")
    private String entityType;

    @Column(name = "entity_id")
    private String entityId;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> features = new HashMap<>();

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();
}
