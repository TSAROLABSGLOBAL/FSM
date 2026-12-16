package com.wfm.inventorystub.material;

import com.wfm.inventorystub.material.MaterialInventoryRequests.ReservationChangeRequest;
import com.wfm.inventorystub.material.MaterialInventoryRequests.ReservationUpdateRequest;
import com.wfm.inventorystub.material.MaterialInventoryRequests.ReserveRequest;
import com.wfm.inventorystub.material.MaterialInventoryResponses.MaterialResponse;
import com.wfm.inventorystub.material.MaterialInventoryResponses.ReservationResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Material Inventory on the material-stock path. Quantity on {@code mi_material} is available stock.
 * Reservations live in {@code mi_reservation} and {@code mi_reservation_line}.
 */
@RestController
@RequestMapping("${material-inventory.api.base-path}")
@Tag(name = "Material Inventory",
        description = "Search available materials and reserve, unreserve, confirm, or release quantities. "
                + "Separate from the serialized-device UIM API.")
public class MaterialInventoryController {

    private final MaterialInventoryService inventory;

    public MaterialInventoryController(MaterialInventoryService inventory) {
        this.inventory = inventory;
    }

    @GetMapping("/materials")
    @Operation(summary = "Search available materials",
            description = "Matches materialId and materialName when those query parameters are present. "
                    + "city keeps materials whose stockLocation is a uim_place in that city. "
                    + "All filters are case-insensitive and partial. A material is returned only when "
                    + "its available quantity is greater than zero. Each match includes every stored attribute.")
    public List<MaterialResponse> search(
            @RequestParam(required = false) String materialId,
            @RequestParam(required = false) String materialName,
            @RequestParam(required = false) String city) {
        return inventory.search(materialId, materialName, city);
    }

    @PostMapping("/reservations")
    @Operation(summary = "Reserve one or more materials",
            description = "Stores the reservation and decreases available quantity by the reserved amount. "
                    + "Uses reservationId when the caller sends one; otherwise generates an id. "
                    + "Rejects a quantity above the available quantity.")
    public ResponseEntity<ReservationResponse> reserve(@Valid @RequestBody ReserveRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(inventory.reserve(request));
    }

    @GetMapping("/reservations/{reservationId}")
    @Operation(summary = "Get a reservation",
            description = "Returns every line with reserved, consumed, and available quantity.")
    public ReservationResponse getReservation(@PathVariable String reservationId) {
        return inventory.get(reservationId);
    }

    @PatchMapping("/reservations/{reservationId}")
    @Operation(operationId = "updateReservation",
            summary = "Update reserved quantities (reserve more, unreserve partially or fully)",
            description = "Sets each listed material's reserved quantity to the given value. A higher value "
                    + "reserves the difference from available stock and adds materials not yet on the "
                    + "reservation. A lower value returns the difference to available stock. Zero unreserves "
                    + "the material and removes the line when nothing is consumed. Consumed quantity is "
                    + "unchanged. Materials not listed are unchanged.")
    public ReservationResponse updateReservation(
            @PathVariable String reservationId,
            @Valid @RequestBody ReservationUpdateRequest request) {
        return inventory.update(reservationId, request);
    }

    @PostMapping("/reservations/{reservationId}/unreserve")
    @Operation(summary = "Unreserve materials",
            description = "Returns the released quantity to the material's available quantity. "
                    + "Only quantity still in reserved status can be released.")
    public ReservationResponse unreserve(
            @PathVariable String reservationId,
            @Valid @RequestBody ReservationChangeRequest request) {
        return inventory.unreserve(reservationId, request);
    }

    @PostMapping("/reservations/{reservationId}/confirm")
    @Operation(summary = "Confirm reserved materials as consumed",
            description = "Moves the given quantity from reserved to consumed. Available quantity stays reduced.")
    public ReservationResponse confirm(
            @PathVariable String reservationId,
            @Valid @RequestBody ReservationChangeRequest request) {
        return inventory.confirm(reservationId, request);
    }

    @PostMapping("/reservations/{reservationId}/release")
    @Operation(summary = "Release consumed materials back to reserved",
            description = "Moves the given quantity from consumed back to reserved. Available quantity is unchanged.")
    public ReservationResponse release(
            @PathVariable String reservationId,
            @Valid @RequestBody ReservationChangeRequest request) {
        return inventory.release(reservationId, request);
    }
}
