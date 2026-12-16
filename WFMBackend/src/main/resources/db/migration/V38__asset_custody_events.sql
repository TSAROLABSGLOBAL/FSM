-- Custody lifecycle events for reserved assets (issued / collected / returned / installed).

ALTER TABLE asset_reservations
    ADD COLUMN IF NOT EXISTS custody_status VARCHAR(32);

ALTER TABLE asset_reservations
    ADD COLUMN IF NOT EXISTS confirmed_serial_number VARCHAR(128);

CREATE TABLE asset_custody_events (
    id                      VARCHAR(24) PRIMARY KEY,
    tenant_id               VARCHAR(64) NOT NULL,
    reservation_id          VARCHAR(24) NOT NULL,
    task_id                 VARCHAR(24) NOT NULL,
    work_order_id           VARCHAR(24),
    event_type              VARCHAR(32) NOT NULL,
    serial_number           VARCHAR(128),
    location                VARCHAR(128),
    notes                   TEXT,
    actor                   VARCHAR(128),
    alternate_resource_ids  JSONB NOT NULL DEFAULT '[]',
    reschedule_suggested    BOOLEAN NOT NULL DEFAULT FALSE,
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_asset_custody_reservation ON asset_custody_events (reservation_id, created_at DESC);
CREATE INDEX idx_asset_custody_task ON asset_custody_events (task_id, created_at DESC);
