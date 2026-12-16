package com.wfm.integrated.integration.inventory.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * Body for the bulk reserve endpoint ({@code POST /resourceReservation}). Mirrors {@code
 * com.wfm.inventorystub.dto.BulkReservationRequest}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record BulkReservationRequest(
        String reservationNumber,
        String reservationType,
        String startDate,
        String expiryDate,
        String reservedForType,
        String reservedFor,
        String reason,
        List<ReservedResource> resources) {

    public record ReservedResource(String resourceId, @JsonProperty("@type") String type) {}
}
