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

/** Append-only record of a closure-policy evaluation or a blocked closure attempt. */
@Data
@Entity
@Table(name = "closure_audit_events")
public class ClosureAuditEventDocument {

    public static final String EVENT_VALIDATION = "closure_validation";
    public static final String EVENT_BLOCKED = "closure_blocked";

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "work_order_id")
    private String workOrderId;

    @Column(name = "task_id")
    private String taskId;

    @Column(name = "event_type")
    private String eventType;

    private boolean allowed;

    @Column(name = "reason_codes")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> reasonCodes = new ArrayList<>();

    private String message;

    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> details = new HashMap<>();

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();
}
