-- Material Inventory. Drops the retired roof-leak inv_* stock tables when present
-- and creates mi_material, mi_reservation, and mi_reservation_line.
-- Runs on every startup (InventorySchemaMigration), so every statement must be re-runnable.
-- Catalog rows are inserted by MaterialInventorySeeder and are not rewritten here.

DROP TABLE IF EXISTS inv_idempotency CASCADE;
DROP TABLE IF EXISTS inv_return CASCADE;
DROP TABLE IF EXISTS inv_consumption CASCADE;
DROP TABLE IF EXISTS inv_material_issue CASCADE;
DROP TABLE IF EXISTS inv_reservation CASCADE;
DROP TABLE IF EXISTS inv_balance CASCADE;
DROP TABLE IF EXISTS inv_location CASCADE;
DROP TABLE IF EXISTS inv_material CASCADE;

CREATE TABLE IF NOT EXISTS mi_material (
    material_id VARCHAR(32) NOT NULL,
    material_name VARCHAR(256) NOT NULL,
    pack_size VARCHAR(64) NOT NULL,
    quantity INTEGER NOT NULL,
    manufacturer VARCHAR(128) NOT NULL,
    specifications VARCHAR(1024),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_mi_material PRIMARY KEY (material_id),
    CONSTRAINT ck_mi_material_quantity_non_negative CHECK (quantity >= 0)
);

-- uim_place.id where the stock is held. Catalog rows get their place from MaterialCatalog.
ALTER TABLE mi_material ADD COLUMN IF NOT EXISTS stock_location VARCHAR(128);
CREATE INDEX IF NOT EXISTS ix_mi_material_stock_location ON mi_material (stock_location);

CREATE TABLE IF NOT EXISTS mi_reservation (
    reservation_id VARCHAR(64) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_mi_reservation PRIMARY KEY (reservation_id)
);

CREATE TABLE IF NOT EXISTS mi_reservation_line (
    reservation_id VARCHAR(64) NOT NULL,
    material_id VARCHAR(32) NOT NULL,
    reserved_quantity INTEGER NOT NULL,
    consumed_quantity INTEGER NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT pk_mi_reservation_line PRIMARY KEY (reservation_id, material_id),
    CONSTRAINT fk_mi_line_reservation FOREIGN KEY (reservation_id) REFERENCES mi_reservation (reservation_id),
    CONSTRAINT fk_mi_line_material FOREIGN KEY (material_id) REFERENCES mi_material (material_id),
    CONSTRAINT ck_mi_line_reserved_non_negative CHECK (reserved_quantity >= 0),
    CONSTRAINT ck_mi_line_consumed_non_negative CHECK (consumed_quantity >= 0)
);

CREATE INDEX IF NOT EXISTS ix_mi_reservation_line_material ON mi_reservation_line (material_id);
