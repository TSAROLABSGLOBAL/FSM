package com.wfm.integrated.evidenceaudit;

public record EvidenceAuditResult(
        EvidenceAuditDecision decision,
        boolean canComplete,
        boolean requiresSupervisorReview,
        String message,
        Integer confidenceScore) {

    public static EvidenceAuditResult autoPass() {
        return new EvidenceAuditResult(
                EvidenceAuditDecision.PASS, true, false, "Evidence audit disabled — auto PASS", 100);
    }
}
