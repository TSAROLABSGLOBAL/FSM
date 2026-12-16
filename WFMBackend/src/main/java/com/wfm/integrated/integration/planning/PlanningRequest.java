package com.wfm.integrated.integration.planning;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/** Domain-neutral request to an external planning system (BoM / network design / work pack). */
public record PlanningRequest(
        String workOrderId,
        String taskId,
        String tenantId,
        String activityType,
        String priority,
        Instant targetDate,
        String siteAddress,
        Map<String, Object> siteLocation,
        List<String> attachmentRefs,
        String correlationId,
        List<String> notifyEmailRecipients,
        Map<String, Object> territory,
        String regionCode) {}
