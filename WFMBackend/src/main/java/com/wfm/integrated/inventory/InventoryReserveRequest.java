package com.wfm.integrated.inventory;

public record InventoryReserveRequest(
        String taskId,
        String workOrderId,
        String tenantId,
        String externalResourceId,
        String resourceType,
        String partNumber,
        String serialNumber,
        String collectionLocation,
        int quantity) {}
