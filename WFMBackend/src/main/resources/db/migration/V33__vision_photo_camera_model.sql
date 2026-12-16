-- Camera model from in-app capture (EXIF Model / device name).
ALTER TABLE task_photos
    ADD COLUMN IF NOT EXISTS camera_model VARCHAR(128);
