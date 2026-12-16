package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body for {@code POST /resource/{id}/disposition} — records what happens to a recovered faulty
 * device: RMA, repair, scrap, restock or return to vendor.
 */
public record DispositionRequest(
        /** RMA | REPAIR | SCRAP | RESTOCK | RETURN_TO_VENDOR. */
        @NotBlank(message = "action is required")
        @Size(max = 32)
        @JsonAlias({"disposition", "dispositionAction", "type"})
        String action,

        /** PENDING | IN_TRANSIT | RECEIVED | COMPLETED | REJECTED. Defaults per action. */
        @Size(max = 32)
        @JsonAlias("dispositionStatus")
        String status,

        /** Mandatory when action = RMA. */
        @Size(max = 128)
        @JsonAlias({"rma", "rmaRef"})
        String rmaNumber,

        @Size(max = 128)
        @JsonAlias({"dispositionVendor", "repairCentre", "repairCenter"})
        String vendor,

        @Size(max = 128)
        String carrier,

        @Size(max = 128)
        @JsonAlias({"trackingNo", "awb"})
        String trackingNumber,

        /** Physical whereabouts of the device after the disposition (warehouse, repair centre, ...). */
        @Size(max = 128)
        @JsonAlias({"stockLocation", "dispositionLocation"})
        String location,

        @Size(max = 1024)
        @JsonAlias("dispositionNotes")
        String notes,

        @Size(max = 128)
        @JsonAlias({"actor", "dispositionBy"})
        String performedBy,

        /** Overrides the lifecycle state implied by the action. */
        @Size(max = 32)
        String lifecycleState) {
}
