package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/**
 * Replacement relationship of a resource, nested on {@link ResourceDto} as {@code replacement}.
 * A faulty device carries {@code replacedByResourceId}; its replacement carries
 * {@code replacesResourceId}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReplacementDto(
        String replacedByResourceId,
        String replacesResourceId,
        OffsetDateTime replacedAt,
        String reason,
        String workOrderId,
        String taskId) {
}
