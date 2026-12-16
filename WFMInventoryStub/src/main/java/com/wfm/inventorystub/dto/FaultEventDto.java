package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;

/** One entry of a resource's fault / replacement / disposition timeline. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FaultEventDto(
        String id,
        String resourceId,
        String eventType,
        String faultCode,
        String severity,
        String description,
        String ticketId,
        String workOrderId,
        String taskId,
        String relatedResourceId,
        String dispositionAction,
        String rmaNumber,
        String fromLifecycleState,
        String toLifecycleState,
        String notes,
        String recordedBy,
        OffsetDateTime occurredAt,
        String source,
        String faultReason,
        String faultReportId,
        List<String> faultEvidenceRefs) {
}
