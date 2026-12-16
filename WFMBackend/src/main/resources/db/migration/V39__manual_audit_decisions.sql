-- Manual auditor decisions for tasks held in manual_audit_pending (PR11).

CREATE TABLE manual_audit_decisions (
    id                  VARCHAR(24) PRIMARY KEY,
    tenant_id           VARCHAR(64) NOT NULL,
    task_id             VARCHAR(24) NOT NULL,
    work_order_id       VARCHAR(24),
    decision            VARCHAR(32) NOT NULL,
    reason              TEXT NOT NULL,
    ai_decision         VARCHAR(32),
    confidence_score    INTEGER,
    actor               VARCHAR(128) NOT NULL,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_manual_audit_task ON manual_audit_decisions (task_id, created_at DESC);
CREATE INDEX idx_manual_audit_tenant ON manual_audit_decisions (tenant_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_task_instances_operational_phase
    ON task_instances (tenant_id, operational_phase);
