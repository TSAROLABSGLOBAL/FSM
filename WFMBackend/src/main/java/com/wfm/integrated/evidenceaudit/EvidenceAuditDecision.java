package com.wfm.integrated.evidenceaudit;

/** Normalized AI evidence-audit outcome for task completion gating. */
public enum EvidenceAuditDecision {
    PASS,
    FAIL,
    /** Maps vision SUPERVISOR_REVIEW / low confidence — routes to manual_audit_pending (PR11). */
    LOW_CONFIDENCE
}
