package com.wfm.integrated.inventory;

import java.util.List;
import java.util.Map;

/** Port for inventory search / reserve / unreserve / consume (UIM or stub). */
public interface InventoryClient {

    List<InventoryResource> search(InventorySearchQuery query);

    InventoryReservationResult reserve(InventoryReserveRequest request);

    void unreserve(String reservationNumber, String externalResourceId);

    /**
     * Suggest alternate stock when a reserved asset is unavailable at collection.
     * Default: empty list.
     */
    default List<InventoryResource> suggestAlternatives(
            String partNumber, String excludeResourceId, String preferredLocation) {
        return List.of();
    }

    /**
     * Mark reserved stock as installed/consumed (UIM lifecycleState=INSTALLED).
     * Default: no-op.
     */
    default void consumeInstall(InventoryConsumeRequest request) {}

    /**
     * Return unused reserved stock (clear reservation without install).
     * Default: delegates to {@link #unreserve}.
     */
    default void returnUnused(String reservationNumber, String externalResourceId) {
        unreserve(reservationNumber, externalResourceId);
    }

    /**
     * Return a faulty recovered CPE/ONT for RMA or scrap (replacement flow).
     * Default: no-op for providers without RMA support.
     */
    default void returnFaulty(InventoryFaultyReturnRequest request) {}
}
