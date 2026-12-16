-- Additive columns for faulty-device replacement.
-- Safe to re-run: Hibernate ddl-auto may already have created the same columns.

ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS fault_status VARCHAR(32);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS fault_code VARCHAR(64);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS fault_severity VARCHAR(32);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS fault_reason VARCHAR(1024);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS fault_reported_at TIMESTAMP WITH TIME ZONE;
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS fault_reported_by VARCHAR(128);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS fault_task_id VARCHAR(128);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS fault_work_order_id VARCHAR(128);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS fault_report_id VARCHAR(128);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS fault_evidence_refs VARCHAR(1024);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS pre_fault_lifecycle_state VARCHAR(32);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS disposition VARCHAR(32);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS rma_number VARCHAR(128);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS replaced_by_resource_id VARCHAR(128);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS replaces_resource_id VARCHAR(128);
ALTER TABLE uim_resource ADD COLUMN IF NOT EXISTS replaced_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE uim_resource_fault_event ADD COLUMN IF NOT EXISTS fault_reason VARCHAR(1024);
ALTER TABLE uim_resource_fault_event ADD COLUMN IF NOT EXISTS fault_report_id VARCHAR(128);
ALTER TABLE uim_resource_fault_event ADD COLUMN IF NOT EXISTS evidence_refs VARCHAR(1024);
ALTER TABLE uim_resource_fault_event ADD COLUMN IF NOT EXISTS source VARCHAR(32);

CREATE INDEX IF NOT EXISTS ix_uim_resource_lifecycle ON uim_resource (lifecycle_state, fault_status);
CREATE INDEX IF NOT EXISTS ix_uim_fault_event_source ON uim_resource_fault_event (source);
