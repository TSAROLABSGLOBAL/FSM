package com.wfm.integrated.integration.crm;

import java.util.Map;

public interface CrmCallbackClient {

    void notifyWorkOrderCreated(
            String workOrderId,
            String externalId,
            String crmOrderId,
            String state,
            String correlationId);

    void notifyWorkOrderStateChange(
            String workOrderId,
            String externalId,
            String crmOrderId,
            String state,
            String correlationId);

    /**
     * State-change callback with optional TMF-style {@code workOrder.extensions} enrichment.
     * Default ignores extensions for simple stubs.
     */
    default void notifyWorkOrderStateChange(
            String workOrderId,
            String externalId,
            String crmOrderId,
            String state,
            String correlationId,
            Map<String, Object> extensions) {
        notifyWorkOrderStateChange(workOrderId, externalId, crmOrderId, state, correlationId);
    }

    void recordInboundEvent(
            String eventType, String crmOrderId, String correlationId, Map<String, Object> payload);
}
