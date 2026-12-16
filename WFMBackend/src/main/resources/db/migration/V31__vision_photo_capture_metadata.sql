-- Per-photo capture metadata: each image keeps its own GPS, capture time, and dimensions.
-- Task-level location remains the geofence target; photo GPS is the capture point.

ALTER TABLE task_photos
    ADD COLUMN IF NOT EXISTS captured_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS file_size BIGINT,
    ADD COLUMN IF NOT EXISTS width INT,
    ADD COLUMN IF NOT EXISTS height INT,
    ADD COLUMN IF NOT EXISTS orientation VARCHAR(16);

-- Backfill capture time from upload time for rows that predate this column.
UPDATE task_photos
SET captured_at = uploaded_at
WHERE captured_at IS NULL;
