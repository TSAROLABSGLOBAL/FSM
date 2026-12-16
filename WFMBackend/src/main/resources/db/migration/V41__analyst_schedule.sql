-- Columns present on JPA entities but missing from earlier Flyway DDL.

ALTER TABLE analysts
    ADD COLUMN IF NOT EXISTS schedule JSONB NOT NULL DEFAULT '[]'::jsonb;

ALTER TABLE task_instances
    ADD COLUMN IF NOT EXISTS travel_time_minutes INT,
    ADD COLUMN IF NOT EXISTS attempt_count INT,
    ADD COLUMN IF NOT EXISTS assignment_score DOUBLE PRECISION;
