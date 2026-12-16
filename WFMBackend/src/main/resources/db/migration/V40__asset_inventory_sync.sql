-- Inventory sync tracking for consume/return on task complete (PR12).

ALTER TABLE asset_reservations
    ADD COLUMN IF NOT EXISTS sync_status VARCHAR(32);

ALTER TABLE asset_reservations
    ADD COLUMN IF NOT EXISTS sync_error TEXT;

ALTER TABLE asset_reservations
    ADD COLUMN IF NOT EXISTS last_sync_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_asset_reservations_sync
    ON asset_reservations (sync_status, updated_at DESC)
    WHERE sync_status IS NOT NULL;
