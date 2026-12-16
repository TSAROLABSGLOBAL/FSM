-- BPMN process key used when starting executeProcess (may differ from order_type with underscores).
ALTER TABLE process_routing_rules
    ADD COLUMN IF NOT EXISTS process_key VARCHAR(256);

UPDATE process_routing_rules
SET process_key = replace(order_type, ':', '_')
WHERE process_key IS NULL;

-- Seed templates use fiber_feasibility_check for both fiber order types today.
UPDATE process_routing_rules
SET process_key = 'fiber_feasibility_check'
WHERE order_type IN ('fiber:feasibility', 'fiber:installation');

ALTER TABLE process_routing_rules
    ALTER COLUMN process_key SET NOT NULL;
