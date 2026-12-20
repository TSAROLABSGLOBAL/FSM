package com.wfm.integrated.process.closure;

/** Structured reason codes stored under {@code output_data.closure_hold.reason_codes}. */
public enum ClosureReasonCode {
    EVIDENCE_INCOMPLETE,
    AUDIT_NOT_CLEARED,
    MANUAL_AUDIT_REJECTED,
    ASSETS_NOT_RECONCILED,
    FAULTY_ASSET_NOT_RETURNED,
    INVENTORY_SYNC_PENDING,
    INVENTORY_SYNC_FAILED,
    SIBLING_TASKS_OPEN,
    EXTERNAL_RESULT_MISSING,
    EXTERNAL_RESULT_FAILED
}
