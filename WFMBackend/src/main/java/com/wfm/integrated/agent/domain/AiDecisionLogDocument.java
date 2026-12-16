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
@Table(name = "ai_decision_log")
public class AiDecisionLogDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId = "default";

    @Column(name = "entity_type")
    private String entityType;

    @Column(name = "entity_id")
    private String entityId;

    private String mode;

    @Column(name = "request_context")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> requestContext = new HashMap<>();

    @Column(name = "heuristic_result")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> heuristicResult;

    @Column(name = "agent_result")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> agentResult;

    @Column(name = "latency_ms")
    private Long latencyMs;

    @Column(name = "user_action")
    private String userAction;

    @Column(name = "user_id")
    private String userId;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();
}
