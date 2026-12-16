package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;
import java.util.List;

/** Current fault state of a resource, nested on {@link ResourceDto} as {@code fault}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FaultDto(
        String status,
        String faultCode,
        String severity,
        String description,
        String ticketId,
        String reportedBy,
        OffsetDateTime reportedAt,
        String clearedBy,
        OffsetDateTime clearedAt,
        Integer faultCount,
        String faultReason,
        String faultTaskId,
        String faultWorkOrderId,
        String faultReportId,
        List<String> faultEvidenceRefs) {
}
