package com.wfm.integrated.integration.inventory.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Body for install / uninstall under a reservation. Mirrors
 * {@code com.wfm.inventorystub.dto.ReservationDeviceRequest}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ReservationDeviceRequest(
        @JsonAlias({"deviceId", "id"}) String resourceId,
        @JsonProperty("@type") String type) {}
