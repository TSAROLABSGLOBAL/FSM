-- Retire standalone fiber_install_* catalogue entries; keep activity-routed FSM
-- and equipment-replacement catalogue processes on the product surface.

DELETE FROM bpmn_process_definitions
WHERE id IN ('cat_fiber_full', 'cat_fiber_lite')
   OR (tenant_id = 'default'
       AND process_key IN (
           'fiber_install_full',
           'fiber_install_lite'
       ));

-- New deployment / install orders resolve to the activity-routed FSM (requestType default = new install).
UPDATE process_routing_rules
SET process_key = 'fsm_activity_routed',
    updated_at = now()
WHERE order_type = 'fiber:installation';

-- Feasibility also uses the same BPMN (requestType = feasibility gateway branch).
UPDATE process_routing_rules
SET process_key = 'fsm_activity_routed',
    updated_at = now()
WHERE order_type = 'fiber:feasibility';

-- Maintenance orders use the same BPMN with requestType = maintenance.
INSERT INTO process_routing_rules (
    id, order_type, categories, service_types, subtypes, enabled, process_key, created_at, updated_at
) VALUES (
    'a00000000000000000000011',
    'fiber:maintenance',
    ARRAY['maintenance', 'broadband', 'fiber'],
    ARRAY['fiber', 'broadband', 'maintenance', 'repair'],
    ARRAY['maintenance', 'repair', 'field'],
    TRUE,
    'fsm_activity_routed',
    now(),
    now()
)
ON CONFLICT (id) DO UPDATE SET
    order_type = EXCLUDED.order_type,
    categories = EXCLUDED.categories,
    service_types = EXCLUDED.service_types,
    subtypes = EXCLUDED.subtypes,
    enabled = EXCLUDED.enabled,
    process_key = EXCLUDED.process_key,
    updated_at = now();

-- Keep OntCpeFailure / equipment replacement routing enabled for Phase 1 demo.
UPDATE process_routing_rules
SET enabled = TRUE,
    process_key = 'fiber_equipment_replacement',
    updated_at = now()
WHERE order_type = 'fiber:equipment_replacement';
