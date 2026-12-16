-- Asset reservations against tasks/work orders (InventoryClient / UIM).

CREATE TABLE asset_reservations (
    id                      VARCHAR(24) PRIMARY KEY,
    tenant_id               VARCHAR(64) NOT NULL,
    task_id                 VARCHAR(24) NOT NULL,
    work_order_id           VARCHAR(24),
    external_resource_id    VARCHAR(128) NOT NULL,
    resource_type           VARCHAR(64),
    part_number             VARCHAR(128),
    serial_number           VARCHAR(128),
    collection_location     VARCHAR(128),
    quantity                INT NOT NULL DEFAULT 1,
    status                  VARCHAR(32) NOT NULL DEFAULT 'reserved',
    reservation_number      VARCHAR(128),
    provider                VARCHAR(32) NOT NULL DEFAULT 'stub',
    created_at              TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at              TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX idx_asset_reservations_task ON asset_reservations (task_id, created_at DESC);
CREATE INDEX idx_asset_reservations_wo ON asset_reservations (work_order_id);
CREATE INDEX idx_asset_reservations_resource ON asset_reservations (external_resource_id, status);
