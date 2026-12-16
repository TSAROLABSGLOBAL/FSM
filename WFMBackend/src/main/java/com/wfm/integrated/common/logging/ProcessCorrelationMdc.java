package com.wfm.integrated.common.logging;

import org.slf4j.MDC;

/** MDC keys that join CRM order, WFM process instance, and BPMN engine execution. */
public final class ProcessCorrelationMdc {

    public static final String ORDER_ID = "orderId";
    public static final String PROCESS_INSTANCE_ID = "processInstanceId";
    public static final String EXECUTION_ID = "executionId";

    private ProcessCorrelationMdc() {}

    public static void put(String orderId, String processInstanceId, String executionId) {
        putIfPresent(ORDER_ID, orderId);
        putIfPresent(PROCESS_INSTANCE_ID, processInstanceId);
        putIfPresent(EXECUTION_ID, executionId);
    }

    public static void clear() {
        MDC.remove(ORDER_ID);
        MDC.remove(PROCESS_INSTANCE_ID);
        MDC.remove(EXECUTION_ID);
    }

    private static void putIfPresent(String key, String value) {
        if (value != null && !value.isBlank()) {
            MDC.put(key, value);
        } else {
            MDC.remove(key);
        }
    }
}
