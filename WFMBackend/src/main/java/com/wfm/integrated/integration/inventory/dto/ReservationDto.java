package com.wfm.integrated.integration.inventory.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * UIM resource reservation returned by the Inventory Stub. Mirrors {@code
 * com.wfm.inventorystub.dto.ReservationDto}.
 */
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
        List<ResourceRef> resources) {}
