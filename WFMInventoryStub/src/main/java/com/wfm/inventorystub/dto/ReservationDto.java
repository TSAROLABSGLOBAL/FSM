package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** UIM resourceReservation JSON representation. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReservationDto(
        String reservationNumber,
        String reservationType,
        String startDate,
        String expiryDate,
        String reservedForType,
        String reservedFor,
        String reason,
        String state,
        List<ResourceRef> resources) {
}
