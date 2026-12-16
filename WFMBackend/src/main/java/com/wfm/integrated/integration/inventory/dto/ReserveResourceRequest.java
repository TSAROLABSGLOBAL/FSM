package com.wfm.integrated.integration.inventory.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Body for reserving a single resource against an (optionally existing) reservation number. Mirrors
 * {@code com.wfm.inventorystub.dto.ReserveResourceRequest}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReserveResourceRequest(
        String reservationNumber,
        String resourceId,
        @JsonProperty("@type") String type,
        String reservationType,
        String startDate,
        String expiryDate,
        String reservedForType,
        String reservedFor,
        String reason) {}
