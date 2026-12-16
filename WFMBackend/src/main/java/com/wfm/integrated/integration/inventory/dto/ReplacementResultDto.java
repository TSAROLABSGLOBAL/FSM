package com.wfm.integrated.integration.inventory.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/** Both sides of {@code POST /resource/{id}/replace}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReplacementResultDto(
        ResourceDto replacedResource, ResourceDto replacementResource, String reason, String workOrderId, String taskId) {}
