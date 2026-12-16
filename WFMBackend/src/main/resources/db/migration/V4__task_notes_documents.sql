CREATE TABLE task_notes (
    id VARCHAR(64) PRIMARY KEY,
    task_id VARCHAR(64) NOT NULL,
    text TEXT NOT NULL,
    created_by VARCHAR(128),
    updated_by VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_task_notes_task_id ON task_notes (task_id);

CREATE TABLE task_documents (
    id VARCHAR(64) PRIMARY KEY,
    task_id VARCHAR(64) NOT NULL,
    filename VARCHAR(512) NOT NULL,
    document_type VARCHAR(64) NOT NULL,
    storage_path TEXT NOT NULL,
    file_size BIGINT NOT NULL DEFAULT 0,
    uploaded_by VARCHAR(128),
    url TEXT,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_task_documents_task_id ON task_documents (task_id);
