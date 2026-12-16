package com.wfm.inventorystub.material;

import java.util.List;

/** Response bodies for the Material Inventory API. */
public final class MaterialInventoryResponses {

    private MaterialInventoryResponses() {
    }

    public record MaterialResponse(
            String materialId,
            String materialName,
            String packSize,
            int quantity,
            String manufacturer,
            String specifications,
            String stockLocation) {
    }

    public record ReservationLineResponse(
            String materialId,
            String materialName,
            String packSize,
            String manufacturer,
            String specifications,
            int reservedQuantity,
            int consumedQuantity,
            int availableQuantity) {
    }

    public record ReservationResponse(
            String reservationId,
            String status,
            List<ReservationLineResponse> materials) {
    }
}
