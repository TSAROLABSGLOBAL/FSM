package com.wfm.integrated.evidenceaudit;

/** Always PASS — used when evidence-audit is disabled. */
public final class NoOpEvidenceAuditClient implements EvidenceAuditClient {

    @Override
    public EvidenceAuditResult audit(String taskId, String tenantId) {
        return EvidenceAuditResult.autoPass();
    }
}
