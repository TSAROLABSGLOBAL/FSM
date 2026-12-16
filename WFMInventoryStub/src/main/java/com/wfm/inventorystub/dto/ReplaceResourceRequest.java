package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Body for {@code POST /resource/{id}/replace} — swaps a faulty in-service device for a
 * replacement taken from stock. {@code id} is the faulty device.
 */
public record ReplaceResourceRequest(
        /** The spare that takes over. Must exist and be available (or reserved for this task). */
        @NotBlank(message = "replacementResourceId is required")
        @Size(max = 128)
        @JsonAlias({"replacementId", "newResourceId", "replacementResource"})
        String replacementResourceId,

        @Size(max = 512)
        @JsonAlias({"replacementReason", "cause"})
        String reason,

        @Size(max = 128)
        @JsonAlias({"actor", "replacedBy"})
        String performedBy,

        @Size(max = 128)
        @JsonAlias({"orderId", "relatedOrderId"})
        String workOrderId,

        @Size(max = 128)
        String taskId,

        /** Serial read off the replacement on site — recorded when it differs from inventory. */
        @Size(max = 128)
        String replacementSerialNumber,

        /** Where the recovered faulty device is dropped off (defaults to its current stock location). */
        @Size(max = 128)
        @JsonAlias({"returnLocation", "recoveryLocation"})
        String recoveredToLocation,

        /**
         * Copy customer/service/place ownership from the faulty device to the replacement.
         * Defaults to true.
         */
        Boolean transferOwnership,

        /**
         * Lifecycle state for the recovered faulty device. Defaults to PENDING_RETURN, i.e.
         * awaiting the disposition decision.
         */
        @Size(max = 32)
        String faultyLifecycleState) {

    public boolean transferOwnershipOrDefault() {
        return transferOwnership == null || transferOwnership;
    }
}
