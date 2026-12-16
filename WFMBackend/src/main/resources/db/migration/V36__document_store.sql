-- DocumentStore metadata: provider + external ref for SharePoint/local planning docs.
-- storage_path may be null for remote-only refs.

ALTER TABLE task_documents
    ALTER COLUMN storage_path DROP NOT NULL;

ALTER TABLE task_documents
    ADD COLUMN IF NOT EXISTS provider VARCHAR(32) NOT NULL DEFAULT 'local';

ALTER TABLE task_documents
    ADD COLUMN IF NOT EXISTS external_ref TEXT;

ALTER TABLE task_documents
    ADD COLUMN IF NOT EXISTS nomenclature_valid BOOLEAN;

CREATE INDEX IF NOT EXISTS idx_task_documents_provider
    ON task_documents (task_id, provider);
