package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Body for install / uninstall under a reservation:
 * POST /resourceReservation/{reservationNumber}/installResource
 * POST /resourceReservation/{reservationNumber}/uninstallResource
 */
public record ReservationDeviceRequest(
        @JsonAlias({"deviceId", "id"}) String resourceId,
        @JsonProperty("@type") String type) {
}
