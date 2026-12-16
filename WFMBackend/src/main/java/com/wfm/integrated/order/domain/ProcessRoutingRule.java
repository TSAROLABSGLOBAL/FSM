package com.wfm.integrated.order.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Data
@Entity
@Table(name = "process_routing_rules")
public class ProcessRoutingRule {

    @Id
    private String id;

    @Column(name = "order_type", nullable = false)
    private String orderType;

    /** BPMN process key passed to {@code ProcessService.executeProcess}. */
    @Column(name = "process_key", nullable = false)
    private String processKey;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(columnDefinition = "text[]", nullable = false)
    private String[] categories;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "service_types", columnDefinition = "text[]", nullable = false)
    private String[] serviceTypes;

    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(columnDefinition = "text[]", nullable = false)
    private String[] subtypes;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;
}
