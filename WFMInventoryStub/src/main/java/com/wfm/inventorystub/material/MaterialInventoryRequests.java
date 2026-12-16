package com.wfm.inventorystub.material;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import java.util.List;

/** Request bodies for the Material Inventory API. */
public final class MaterialInventoryRequests {

    private MaterialInventoryRequests() {
    }

    public record MaterialQuantity(
            @NotBlank String materialId,
            @Positive int quantity) {
    }

    public record ReserveRequest(
            String reservationId,
            @NotEmpty List<@Valid MaterialQuantity> materials) {
    }

    public record ReservationChangeRequest(
            @NotEmpty List<@Valid MaterialQuantity> materials) {
    }

    /** Target reserved quantity for one material. Zero unreserves the whole reserved quantity. */
    public record MaterialTarget(
            @NotBlank String materialId,
            @PositiveOrZero int quantity) {
    }

    public record ReservationUpdateRequest(
            @NotEmpty List<@Valid MaterialTarget> materials) {
    }
}
