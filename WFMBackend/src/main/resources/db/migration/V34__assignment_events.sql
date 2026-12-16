CREATE TABLE assignment_events (
    id                      VARCHAR(24) PRIMARY KEY,
    tenant_id               VARCHAR(64) NOT NULL,
    task_id                 VARCHAR(24) NOT NULL,
    from_technician_id      VARCHAR(24),
    to_technician_id        VARCHAR(24),
    reason                  TEXT,
    actor                   VARCHAR(128),
    source                  VARCHAR(32) NOT NULL,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_assignment_events_task ON assignment_events (task_id, created_at DESC);
CREATE INDEX idx_assignment_events_tenant ON assignment_events (tenant_id, created_at DESC);
