package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonAlias;

/**
 * Body for assigning / unassigning a device to a place:
 * POST /place/{id}/assignDevice
 * POST /place/{id}/unassignDevice
 */
public record AssignDeviceRequest(
        @JsonAlias({"deviceId", "id", "resourceRef"}) String resourceId) {
}
