CREATE TABLE process_routing_rules (
    id            VARCHAR(24)  PRIMARY KEY,
    order_type    VARCHAR(256) NOT NULL,
    categories    TEXT[]       NOT NULL DEFAULT '{}',
    service_types TEXT[]       NOT NULL DEFAULT '{}',
    subtypes      TEXT[]       NOT NULL DEFAULT '{}',
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);

CREATE INDEX idx_proc_routing_enabled ON process_routing_rules (enabled);
CREATE INDEX idx_proc_routing_type    ON process_routing_rules (order_type);

-- Seed with the rules that were previously hard-coded in OrderService.DIRECT_RULES
INSERT INTO process_routing_rules (id, order_type, categories, service_types, subtypes) VALUES
  ('a00000000000000000000001', 'roofing:inspection_repair', ARRAY['roofing'],                             ARRAY['roofing'],                     ARRAY['inspection_repair']),
  ('a00000000000000000000002', 'roofing:emergency_leak',    ARRAY['roofing'],                             ARRAY['roofing'],                     ARRAY['emergency_leak']),
  ('a00000000000000000000003', 'collision:body_repair',     ARRAY['automotive'],                          ARRAY['collision'],                   ARRAY['body_repair']),
  ('a00000000000000000000004', 'plumbing:service_repair',   ARRAY['plumbing'],                            ARRAY['plumbing'],                    ARRAY['service_repair']),
  ('a00000000000000000000005', 'hvac:maintenance',          ARRAY['hvac'],                                ARRAY['hvac'],                        ARRAY['maintenance']),
  ('a00000000000000000000006', 'electrical:install_or_repair', ARRAY['electrical'],                       ARRAY['electrical'],                  ARRAY['install_or_repair']),
  ('a00000000000000000000007', 'veterinary:wellness_visit', ARRAY['veterinary'],                          ARRAY['veterinary'],                  ARRAY['wellness_visit']),
  ('a00000000000000000000008', 'fiber:feasibility',         ARRAY['broadband', 'fiber'],                  ARRAY['fiber', 'broadband'],          ARRAY['feasibility']),
  ('a00000000000000000000009', 'fiber:installation',        ARRAY['broadband', 'broadbandinstallation'],  ARRAY['fiber', 'broadband', 'install'],ARRAY['installation', 'ont', 'field']);
