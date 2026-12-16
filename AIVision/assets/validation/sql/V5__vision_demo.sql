-- Legacy filename kept for docs; Flyway applies V26/V27 under WFMBackend.
-- Vision-only tables for M1 demo (no UIM / task_device_assignments)
-- Apply as WFMBackend Flyway: V5__vision_demo.sql
-- Inventory comes from mock-inventory.json via MockInventoryService

CREATE TABLE task_photos (
    id                  VARCHAR(64) PRIMARY KEY,
    tenant_id           VARCHAR(64) NOT NULL DEFAULT 'default',
    task_instance_id    VARCHAR(64) NOT NULL,
    order_id            VARCHAR(64),
    capture_step        INT NOT NULL,
    photo_type          VARCHAR(64) NOT NULL,
    file_path           VARCHAR(512) NOT NULL,
    content_hash        VARCHAR(128),
    uploaded_by         VARCHAR(128),
    uploaded_at         TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    gps_lat             DOUBLE PRECISION,
    gps_lng             DOUBLE PRECISION,
    status              VARCHAR(32) NOT NULL DEFAULT 'uploaded',
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_task_photos_task ON task_photos(task_instance_id);
CREATE UNIQUE INDEX uq_task_photos_step ON task_photos(task_instance_id, capture_step);

CREATE TABLE photo_analyses (
    id                  VARCHAR(64) PRIMARY KEY,
    task_photo_id       VARCHAR(64) NOT NULL REFERENCES task_photos(id),
    provider            VARCHAR(64) NOT NULL DEFAULT 'demo-stub',
    analysis_json       JSONB NOT NULL DEFAULT '{}',
    opencv_json         JSONB NOT NULL DEFAULT '{}',
    status              VARCHAR(32) NOT NULL DEFAULT 'completed',
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_photo_analyses_photo ON photo_analyses(task_photo_id);

CREATE TABLE evidence (
    id                  VARCHAR(64) PRIMARY KEY,
    task_instance_id    VARCHAR(64) NOT NULL,
    task_photo_id       VARCHAR(64) REFERENCES task_photos(id),
    photo_type          VARCHAR(64) NOT NULL,
    evidence_type       VARCHAR(64) NOT NULL,
    evidence_key        VARCHAR(128) NOT NULL,
    evidence_value      TEXT NOT NULL,
    confidence          DOUBLE PRECISION,
    source              VARCHAR(32) NOT NULL DEFAULT 'vision',
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_evidence_task ON evidence(task_instance_id);

CREATE TABLE evaluation_results (
    id                  VARCHAR(64) PRIMARY KEY,
    task_instance_id    VARCHAR(64) NOT NULL UNIQUE,
    overall_status      VARCHAR(32) NOT NULL,
    score               DOUBLE PRECISION,
    can_complete_task   BOOLEAN NOT NULL DEFAULT FALSE,
    evaluated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE rule_results (
    id                  VARCHAR(64) PRIMARY KEY,
    evaluation_id       VARCHAR(64) NOT NULL REFERENCES evaluation_results(id),
    rule_id             VARCHAR(128) NOT NULL,
    rule_name           VARCHAR(256),
    pass                BOOLEAN NOT NULL,
    severity            VARCHAR(32) NOT NULL DEFAULT 'ERROR',
    expected_value      TEXT,
    actual_value        TEXT,
    message             TEXT,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_rule_results_eval ON rule_results(evaluation_id);

CREATE TABLE manager_reviews (
    id                  VARCHAR(64) PRIMARY KEY,
    task_instance_id    VARCHAR(64) NOT NULL,
    evaluation_id       VARCHAR(64) REFERENCES evaluation_results(id),
    decision            VARCHAR(32) NOT NULL,
    comment             TEXT,
    reviewed_by         VARCHAR(128) NOT NULL,
    reviewed_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
