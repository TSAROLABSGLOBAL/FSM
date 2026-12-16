CREATE TABLE crm_trouble_ticket_links (
    id              VARCHAR(24) PRIMARY KEY,
    ticket_id       VARCHAR(24) NOT NULL,
    crm_ticket_id   VARCHAR(128),
    work_order_id   VARCHAR(24) REFERENCES orders(id),
    external_id     VARCHAR(128),
    tmf_status      VARCHAR(32) NOT NULL DEFAULT 'acknowledged',
    ticket_type     VARCHAR(64),
    severity        VARCHAR(32),
    priority        VARCHAR(32),
    name            VARCHAR(256),
    description     TEXT,
    related_place   JSONB,
    related_party   JSONB,
    related_entity  JSONB,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    last_update     TIMESTAMPTZ NOT NULL DEFAULT now(),
    UNIQUE (ticket_id),
    UNIQUE (external_id)
);

CREATE INDEX idx_crm_trouble_ticket_links_crm_ticket ON crm_trouble_ticket_links (crm_ticket_id);
CREATE INDEX idx_crm_trouble_ticket_links_work_order ON crm_trouble_ticket_links (work_order_id);
