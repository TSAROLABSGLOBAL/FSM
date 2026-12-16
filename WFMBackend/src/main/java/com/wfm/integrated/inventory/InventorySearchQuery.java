package com.wfm.integrated.inventory;

public record InventorySearchQuery(
        String q,
        String partNumber,
        String serialNumber,
        String resourceId,
        String type,
        String location,
        boolean availableOnly,
        int limit,
        int offset) {}
