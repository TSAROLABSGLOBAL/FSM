package com.wfm.integrated.integration.testresult;

/** BPMN message, wait-state, and process-variable names for external test-result signaling. */
public final class ExternalTestResultBpmn {

    public static final String MESSAGE_NAME = "externalTestResultReceived";
    public static final String CATCH_EVENT_ID = "externalTestResultReceived";
    public static final String ACCEPTANCE_TASK_DEFINITION = "fiber_acceptance_test";
    public static final String RETEST_TASK_DEFINITION = "fiber_acceptance_retest";
    public static final String WAIT_KEY = "bpmn_message_wait";

    public static final String VAR_STATUS = "externalResultStatus";
    public static final String VAR_RESULT_ID = "externalResultId";
    public static final String VAR_SLOT = "externalResultSlot";

    private ExternalTestResultBpmn() {}
}
