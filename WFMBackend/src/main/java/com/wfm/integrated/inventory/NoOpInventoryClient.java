package com.wfm.integrated.inventory;

import com.wfm.integrated.common.exception.BusinessRuleViolationException;
import java.util.List;

/** Default: inventory reservation disabled. */
public final class NoOpInventoryClient implements InventoryClient {

    @Override
    public List<InventoryResource> search(InventorySearchQuery query) {
        return List.of();
    }

    @Override
    public InventoryReservationResult reserve(InventoryReserveRequest request) {
        throw new BusinessRuleViolationException("Inventory provider is noop; reservation is disabled");
    }

    @Override
    public void unreserve(String reservationNumber, String externalResourceId) {
        // no-op
    }
}
