CREATE TABLE crm_appointment_links (
    id              VARCHAR(24) PRIMARY KEY,
    appointment_id  VARCHAR(24) NOT NULL REFERENCES scheduling_appointments(id),
    crm_order_id    VARCHAR(128),
    work_order_id   VARCHAR(24),
    external_id     VARCHAR(128),
    tmf_status      VARCHAR(32) NOT NULL DEFAULT 'initialized',
    category        VARCHAR(128),
    description     TEXT,
    related_place   JSONB,
    related_party   JSONB,
    related_entity  JSONB,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (appointment_id),
    UNIQUE (external_id)
);

CREATE INDEX idx_crm_appointment_links_crm_order ON crm_appointment_links (crm_order_id);
CREATE INDEX idx_crm_appointment_links_work_order ON crm_appointment_links (work_order_id);
