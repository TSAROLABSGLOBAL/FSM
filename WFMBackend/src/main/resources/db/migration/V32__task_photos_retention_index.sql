-- Speeds up the scheduled retention purge that selects task_photos by created_at.
CREATE INDEX IF NOT EXISTS idx_task_photos_created_at ON task_photos (created_at);
