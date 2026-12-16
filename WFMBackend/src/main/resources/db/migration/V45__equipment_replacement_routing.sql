-- Route OntCpeFailure / equipment fault orders onto the replacement BPMN catalogue process.
INSERT INTO process_routing_rules (
    id, order_type, categories, service_types, subtypes, enabled, process_key, created_at, updated_at
) VALUES (
    'a00000000000000000000010',
    'fiber:equipment_replacement',
    ARRAY['ontcpefailure', 'equipmentfault'],
    ARRAY['fiber', 'broadband', 'install', 'fault', 'replacement'],
    ARRAY['replacement', 'fault', 'ont', 'cpe', 'field'],
    TRUE,
    'fiber_equipment_replacement',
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
