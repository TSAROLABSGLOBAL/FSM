CREATE TABLE crm_work_order_links (
    id              VARCHAR(24) PRIMARY KEY,
    crm_order_id    VARCHAR(128) NOT NULL,
    work_order_id   VARCHAR(24) NOT NULL REFERENCES orders(id),
    tmf_external_id VARCHAR(128),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (crm_order_id),
    UNIQUE (tmf_external_id)
);

CREATE INDEX idx_crm_work_order_links_work_order ON crm_work_order_links (work_order_id);

CREATE TABLE crm_integration_events (
    id              VARCHAR(24) PRIMARY KEY,
    crm_order_id    VARCHAR(128),
    work_order_id   VARCHAR(24),
    direction       VARCHAR(16) NOT NULL,
    event_type      VARCHAR(64) NOT NULL,
    payload         JSONB,
    correlation_id  VARCHAR(64),
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_crm_integration_events_crm_order ON crm_integration_events (crm_order_id);
