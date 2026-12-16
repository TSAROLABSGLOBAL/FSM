package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/** Response of {@code POST /resource/{id}/replace} — both sides of the swap after the update. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReplacementResultDto(
        ResourceDto replacedResource,
        ResourceDto replacementResource,
        OffsetDateTime replacedAt,
        String reason,
        String workOrderId,
        String taskId) {
}
