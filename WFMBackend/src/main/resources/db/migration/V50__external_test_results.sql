-- Durable store for results submitted by external test systems (POST /integration/test-results).
-- One row per (source_system, external_result_id); repeat submissions are recorded as events
-- against the original row instead of new results.
-- work_order_id / task_id hold resolved WFM ids only; unresolved upstream order references go in
-- external_order_id. ON DELETE SET NULL keeps results when orders/tasks are removed (e.g. reseed).

CREATE TABLE external_test_results (
    id                  VARCHAR(24) PRIMARY KEY,
    external_result_id  VARCHAR(128) NOT NULL,
    source_system       VARCHAR(64) NOT NULL,
    work_order_id       VARCHAR(24) REFERENCES orders (id) ON DELETE SET NULL,
    external_order_id   VARCHAR(128),
    task_id             VARCHAR(24) REFERENCES task_instances (id) ON DELETE SET NULL,
    test_type           VARCHAR(64) NOT NULL,
    status              VARCHAR(16) NOT NULL,
    link_status         VARCHAR(32) NOT NULL,
    measured_at         TIMESTAMPTZ NOT NULL,
    received_at         TIMESTAMPTZ NOT NULL,
    result_payload      JSONB NOT NULL DEFAULT '{}',
    idempotency_key     VARCHAR(255),
    correlation_id      VARCHAR(128),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uq_external_test_results_source_result UNIQUE (source_system, external_result_id),
    CONSTRAINT uq_external_test_results_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT ck_external_test_results_status CHECK (status IN ('passed', 'failed', 'error'))
);

CREATE INDEX idx_external_test_results_work_order ON external_test_results (work_order_id, measured_at DESC);
CREATE INDEX idx_external_test_results_task ON external_test_results (task_id, measured_at DESC);
CREATE INDEX idx_external_test_results_external_order ON external_test_results (external_order_id);
CREATE INDEX idx_external_test_results_link_status ON external_test_results (link_status, received_at);

CREATE TABLE external_test_result_events (
    id               VARCHAR(24) PRIMARY KEY,
    test_result_id   VARCHAR(24) NOT NULL REFERENCES external_test_results (id) ON DELETE CASCADE,
    event_type       VARCHAR(32) NOT NULL,
    link_status      VARCHAR(32),
    idempotency_key  VARCHAR(255),
    correlation_id   VARCHAR(128),
    message          TEXT,
    details          JSONB NOT NULL DEFAULT '{}',
    created_at       TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_external_test_result_events_result ON external_test_result_events (test_result_id, created_at);
CREATE INDEX idx_external_test_result_events_correlation ON external_test_result_events (correlation_id);
