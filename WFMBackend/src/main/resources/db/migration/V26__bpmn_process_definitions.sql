CREATE TABLE bpmn_process_definitions (
    id              VARCHAR(24)  PRIMARY KEY,
    tenant_id       VARCHAR(64)  NOT NULL DEFAULT 'default',
    name            VARCHAR(256) NOT NULL,
    description     TEXT,
    process_key     VARCHAR(256) NOT NULL,
    bpmn_xml        TEXT         NOT NULL,
    version         VARCHAR(32)  NOT NULL DEFAULT '1.0',
    category        VARCHAR(128),
    tags            JSONB,
    status          VARCHAR(32)  NOT NULL DEFAULT 'draft',
    parsed_tasks    JSONB,
    metadata        JSONB,
    created_by      VARCHAR(128),
    updated_by      VARCHAR(128),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_bpmn_proc_def_tenant  ON bpmn_process_definitions (tenant_id);
CREATE INDEX idx_bpmn_proc_def_status  ON bpmn_process_definitions (status);
CREATE INDEX idx_bpmn_proc_def_key     ON bpmn_process_definitions (process_key);