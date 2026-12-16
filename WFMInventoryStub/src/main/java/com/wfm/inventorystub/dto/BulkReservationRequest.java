package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * Body for the bulk reserve call (one reservation number covers many resources):
 * POST /resourceReservation
 */
public record BulkReservationRequest(
        String reservationNumber,
        String reservationType,
        String startDate,
        String expiryDate,
        String reservedForType,
        String reservedFor,
        String reason,
        List<ReservedResource> resources) {

    public record ReservedResource(
            String resourceId,
            @JsonProperty("@type") String type) {
    }
}
