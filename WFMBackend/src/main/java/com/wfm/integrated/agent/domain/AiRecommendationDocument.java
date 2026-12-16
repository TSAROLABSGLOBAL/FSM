package com.wfm.integrated.agent.domain;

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
@Table(name = "ai_recommendations")
public class AiRecommendationDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId = "default";

    @Column(name = "entity_type")
    private String entityType;

    @Column(name = "entity_id")
    private String entityId;

    @Column(name = "technician_id")
    private String technicianId;

    private int rank = 1;

    private double confidence;

    private double score;

    private String rationale;

    @Column(name = "score_breakdown")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> scoreBreakdown = new HashMap<>();

    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> factors = new ArrayList<>();

    private String source = "HEURISTIC";

    private String status = "PENDING";

    @Column(name = "batch_id")
    private String batchId;

    @Column(name = "approved_by")
    private String approvedBy;

    @Column(name = "rejected_by")
    private String rejectedBy;

    @Column(name = "rejection_reason")
    private String rejectionReason;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
