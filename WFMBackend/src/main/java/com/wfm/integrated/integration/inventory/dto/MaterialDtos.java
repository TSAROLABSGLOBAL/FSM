package com.wfm.integrated.integration.inventory.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

/** Payloads of the inventory stub Material Inventory ({@code /material-stock}) API. */
public final class MaterialDtos {

    private MaterialDtos() {}

    /**
     * A searchable material. {@code quantity} is the available stock; {@code stockLocation} is the
     * inventory place id holding it.
     */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MaterialDto(
            String materialId,
            String materialName,
            String packSize,
            int quantity,
            String manufacturer,
            String specifications,
            String stockLocation) {}

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MaterialReservationLineDto(
            String materialId,
            String materialName,
            String packSize,
            String manufacturer,
            String specifications,
            int reservedQuantity,
            int consumedQuantity,
            int availableQuantity) {}

    /** {@code status} is RESERVED, PARTIALLY_CONSUMED, CONSUMED or UNRESERVED. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record MaterialReservationDto(
            String reservationId, String status, List<MaterialReservationLineDto> materials) {}

    public record MaterialQuantity(String materialId, int quantity) {}

    public record ReserveMaterialsRequest(String reservationId, List<MaterialQuantity> materials) {}

    /** Body for reserve-update, unreserve, confirm and release. */
    public record MaterialLinesRequest(List<MaterialQuantity> materials) {}
}
