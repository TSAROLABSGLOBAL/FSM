package com.wfm.integrated.integration.planning;

import java.util.Map;

/** Inbound event when an external planner has produced (or rejected) a plan/BoM. */
public record PlanReadyEvent(
        String workOrderId,
        String taskId,
        String tenantId,
        String planRef,
        String bomRef,
        String planVersion,
        String approvalStatus,
        Map<String, Object> metadata) {}
