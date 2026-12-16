package com.wfm.integrated.evidenceaudit;

/** Port for AI photo / evidence audit before task completion. */
public interface EvidenceAuditClient {

    EvidenceAuditResult audit(String taskId, String tenantId);
}
