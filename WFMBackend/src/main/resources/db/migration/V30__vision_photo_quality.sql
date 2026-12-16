-- OpenCV image-quality gate for uploaded validation photos.
-- quality_report holds the serialised ImageQualityReportDto so the mobile app can
-- re-render failure reasons after a refresh without re-analysing the file.

ALTER TABLE task_photos
    ADD COLUMN IF NOT EXISTS quality_status     VARCHAR(32),
    ADD COLUMN IF NOT EXISTS quality_report     TEXT,
    ADD COLUMN IF NOT EXISTS quality_checked_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_task_photos_quality_status
    ON task_photos(task_instance_id, quality_status);
