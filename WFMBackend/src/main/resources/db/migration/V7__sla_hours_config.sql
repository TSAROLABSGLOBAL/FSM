ALTER TABLE scheduling_config
    ADD COLUMN IF NOT EXISTS sla_hours_by_priority JSONB NOT NULL DEFAULT '{"critical":4,"emergency":4,"high":8,"medium":24,"low":48}'::jsonb;
