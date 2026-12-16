package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonAlias;
import jakarta.validation.constraints.Size;

/**
 * Body for {@code POST /resource/{id}/clearFault} — the fault was resolved in place (no swap).
 * Every field is optional; an empty body is accepted.
 */
public record ClearFaultRequest(
        @Size(max = 128)
        @JsonAlias({"actor", "resolvedBy"})
        String clearedBy,

        @Size(max = 512)
        @JsonAlias({"resolution", "reason"})
        String resolutionNotes,

        @Size(max = 128)
        @JsonAlias({"troubleTicketId", "faultTicketId"})
        String ticketId,

        /**
         * Lifecycle state to restore. Defaults to INSTALLED for a device still in service,
         * otherwise UNAVAILABLE (back to stock).
         */
        @Size(max = 32)
        String lifecycleState) {
}
