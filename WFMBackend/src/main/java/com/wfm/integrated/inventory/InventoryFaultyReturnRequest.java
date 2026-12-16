package com.wfm.integrated.inventory;

/** Request to return a faulty recovered asset (RMA / scrap) during equipment replacement. */
public record InventoryFaultyReturnRequest(
        String taskId,
        String workOrderId,
        String tenantId,
        String externalResourceId,
        String reservationNumber,
        String serialNumber,
        String resourceType,
        String location,
        String notes) {}
