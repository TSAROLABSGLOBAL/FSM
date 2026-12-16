package com.wfm.integrated.inventory;

/** Request to mark a reserved resource as installed/consumed in inventory. */
public record InventoryConsumeRequest(
        String taskId,
        String workOrderId,
        String tenantId,
        String externalResourceId,
        String reservationNumber,
        String serialNumber,
        String resourceType,
        String collectionLocation) {}
