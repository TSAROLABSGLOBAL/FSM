-- Additive operational phase beside existing status (FSM sequence lifecycle).
-- Stub phases (planning/asset/evidence/audit/inventory/exception) advance in later PRs.

ALTER TABLE task_instances
    ADD COLUMN IF NOT EXISTS operational_phase VARCHAR(64);

ALTER TABLE orders
    ADD COLUMN IF NOT EXISTS operational_phase VARCHAR(64);

UPDATE task_instances
SET operational_phase = CASE
    WHEN status IS NULL OR btrim(status) = '' OR lower(status) = 'pending'
        THEN 'planning_pending'
    ELSE lower(status)
END
WHERE operational_phase IS NULL;

UPDATE orders
SET operational_phase = CASE
    WHEN status IS NULL OR btrim(status) = '' OR lower(status) = 'pending'
        THEN 'planning_pending'
    ELSE lower(status)
END
WHERE operational_phase IS NULL;

CREATE INDEX IF NOT EXISTS idx_task_instances_operational_phase
    ON task_instances (tenant_id, operational_phase);

CREATE INDEX IF NOT EXISTS idx_orders_operational_phase
    ON orders (operational_phase);
