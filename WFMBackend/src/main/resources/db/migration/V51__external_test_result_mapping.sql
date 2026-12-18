-- Resolution target of an external test result, taken from wfm.integration.test-results.mappings
-- at intake: the WFM task definition (BPMN user-task id) the result belongs to and the evidence
-- slot it fills. Recorded even while the task does not exist yet (link_status = 'pending_task') so
-- the result can be attached when a task of that definition is created on the work order.

ALTER TABLE external_test_results
    ADD COLUMN task_definition_id VARCHAR(128),
    ADD COLUMN evidence_slot      VARCHAR(64);

CREATE INDEX idx_external_test_results_pending_task
    ON external_test_results (work_order_id, task_definition_id, measured_at)
    WHERE link_status = 'pending_task';
