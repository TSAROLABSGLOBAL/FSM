package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Body for the single-resource reserve call:
 * POST /resourceReservation/{reservationNumber}/reserveResource
 */
public record ReserveResourceRequest(
        String reservationNumber,
        String resourceId,
        @JsonProperty("@type") String type,
        String reservationType,
        String startDate,
        String expiryDate,
        String reservedForType,
        String reservedFor,
        String reason) {
}
