-- AI agent foundation: audit, recommendations, scheduling telemetry

CREATE TABLE ai_decision_log (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    entity_type VARCHAR(32) NOT NULL,
    entity_id VARCHAR(24) NOT NULL,
    mode VARCHAR(16) NOT NULL,
    request_context JSONB NOT NULL DEFAULT '{}',
    heuristic_result JSONB,
    agent_result JSONB,
    latency_ms BIGINT,
    user_action VARCHAR(32),
    user_id VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_ai_decision_log_tenant_created ON ai_decision_log (tenant_id, created_at DESC);
CREATE INDEX idx_ai_decision_log_entity ON ai_decision_log (entity_type, entity_id);

CREATE TABLE ai_recommendations (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    entity_type VARCHAR(32) NOT NULL,
    entity_id VARCHAR(24) NOT NULL,
    technician_id VARCHAR(24) NOT NULL,
    rank INT NOT NULL DEFAULT 1,
    confidence DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    score DOUBLE PRECISION NOT NULL DEFAULT 0.0,
    rationale TEXT,
    score_breakdown JSONB NOT NULL DEFAULT '{}',
    factors JSONB NOT NULL DEFAULT '[]',
    source VARCHAR(16) NOT NULL DEFAULT 'HEURISTIC',
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    batch_id VARCHAR(24) NOT NULL,
    approved_by VARCHAR(128),
    rejected_by VARCHAR(128),
    rejection_reason TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_ai_recommendations_entity_status ON ai_recommendations (entity_type, entity_id, status);
CREATE INDEX idx_ai_recommendations_batch ON ai_recommendations (batch_id);

CREATE TABLE scheduling_telemetry (
    id VARCHAR(24) PRIMARY KEY,
    tenant_id VARCHAR(64) NOT NULL DEFAULT 'default',
    entity_type VARCHAR(32) NOT NULL,
    entity_id VARCHAR(24) NOT NULL,
    features JSONB NOT NULL DEFAULT '{}',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_scheduling_telemetry_entity ON scheduling_telemetry (entity_type, entity_id, created_at DESC);
