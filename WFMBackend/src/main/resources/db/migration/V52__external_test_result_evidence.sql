-- Evidence processing state of an external test result: whether it has been written to its task's
-- output_data.evidence.test_results, and the report document attached through the DocumentStore.
--   evidence_status: pending  - not yet written (no task yet, or not processed)
--                    attached - written to task evidence (see document_status for the report)
--                    failed   - processing failed and was rolled back; retried on resubmission
--   document_status: none | attached | reused | rejected | failed
-- document_sha256 lets a report already attached to the task be reused instead of stored twice.

ALTER TABLE external_test_results
    ADD COLUMN evidence_status      VARCHAR(16) NOT NULL DEFAULT 'pending',
    ADD COLUMN document_status      VARCHAR(16),
    ADD COLUMN document_id          VARCHAR(64),
    ADD COLUMN document_sha256      VARCHAR(64),
    ADD COLUMN evidence_error       TEXT,
    ADD COLUMN evidence_updated_at  TIMESTAMPTZ,
    ADD CONSTRAINT ck_external_test_results_evidence_status
        CHECK (evidence_status IN ('pending', 'attached', 'failed')),
    ADD CONSTRAINT ck_external_test_results_document_status
        CHECK (document_status IS NULL OR document_status IN ('none', 'attached', 'reused', 'rejected', 'failed'));

CREATE INDEX idx_external_test_results_task_document
    ON external_test_results (task_id, document_sha256)
    WHERE document_id IS NOT NULL;
