-- Persist the technician's actual upload filename separately from the on-disk
-- storage path ({uuid}_{sanitizedName}). Filename validation compares this
-- value to evidenceGroups[].sampleImage.

ALTER TABLE task_photos
    ADD COLUMN IF NOT EXISTS original_file_name VARCHAR(255);

UPDATE task_photos
SET original_file_name = regexp_replace(
        regexp_replace(file_path, '^.*[\\/]', ''),
        '^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}_',
        ''
    )
WHERE original_file_name IS NULL
  AND file_path IS NOT NULL;
