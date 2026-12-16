-- Route fibre installation orders onto the full BPMN catalogue process.
UPDATE process_routing_rules
SET process_key = 'fiber_install_full',
    updated_at = now()
WHERE order_type = 'fiber:installation';

-- Feasibility remains on the seeded template key until a dedicated BPMN is published.
UPDATE process_routing_rules
SET process_key = 'fiber_feasibility_check',
    updated_at = now()
WHERE order_type = 'fiber:feasibility'
  AND (process_key IS NULL OR process_key = 'fiber_feasibility' OR process_key = replace(order_type, ':', '_'));
