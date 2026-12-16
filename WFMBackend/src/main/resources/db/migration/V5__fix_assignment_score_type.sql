-- Fix column type: assignment_score was created as DECIMAL(5,2) in V3 but the JPA
-- entity maps Double to DOUBLE PRECISION. Align the DB column to avoid Hibernate
-- schema validation failures.
ALTER TABLE task_instances
    ALTER COLUMN assignment_score TYPE DOUBLE PRECISION
        USING assignment_score::DOUBLE PRECISION;
