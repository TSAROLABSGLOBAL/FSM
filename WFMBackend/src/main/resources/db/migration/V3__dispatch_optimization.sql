-- Dispatch optimization telemetry columns on task_instances
ALTER TABLE task_instances
    ADD COLUMN IF NOT EXISTS travel_time_minutes INT,
    ADD COLUMN IF NOT EXISTS attempt_count       INT NOT NULL DEFAULT 1,
    ADD COLUMN IF NOT EXISTS assignment_score    DECIMAL(5,2);

-- Analyst schedule for real calendar conflict checking (mirrors technicians.calendar format)
ALTER TABLE analysts
    ADD COLUMN IF NOT EXISTS schedule JSONB NOT NULL DEFAULT '[]';

-- Composite index for analytics queries: status + tenant + SLA deadline
CREATE INDEX IF NOT EXISTS idx_task_instances_analytics
    ON task_instances (status, tenant_id, scheduled_end);
