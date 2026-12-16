package com.wfm.integrated.inventory;

public record InventoryReservationResult(
        String reservationNumber,
        String externalResourceId,
        String status,
        String collectionLocation) {}
