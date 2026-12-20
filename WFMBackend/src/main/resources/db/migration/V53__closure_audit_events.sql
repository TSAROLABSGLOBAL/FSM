-- Append-only audit trail for ClosurePolicy evaluations and blocked closure attempts.
-- Recorded when wfm.fsm.closure.enabled=true; used for task complete and work-order close.

CREATE TABLE closure_audit_events (
    id              VARCHAR(24) PRIMARY KEY,
    tenant_id       VARCHAR(64) NOT NULL,
    work_order_id   VARCHAR(24),
    task_id         VARCHAR(24),
    event_type      VARCHAR(32) NOT NULL,
    allowed         BOOLEAN NOT NULL,
    reason_codes    JSONB NOT NULL DEFAULT '[]',
    message         TEXT,
    details         JSONB NOT NULL DEFAULT '{}',
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_closure_audit_events_task ON closure_audit_events (task_id, created_at DESC);
CREATE INDEX idx_closure_audit_events_order ON closure_audit_events (work_order_id, created_at DESC);
CREATE INDEX idx_closure_audit_events_type ON closure_audit_events (event_type, created_at DESC);
