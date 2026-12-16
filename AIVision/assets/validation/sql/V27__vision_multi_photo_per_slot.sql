-- Allow multiple photos per validation rule (photo slot)
-- Replaces one-photo-per-slot unique constraint

DROP INDEX IF EXISTS uq_task_photos_step;

CREATE INDEX IF NOT EXISTS idx_task_photos_task_slot
    ON task_photos(task_instance_id, capture_step);
