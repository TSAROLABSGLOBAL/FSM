package com.wfm.integrated.inventory;

import java.util.Map;

public record InventoryResource(
        String id,
        String resourceType,
        String name,
        String partNumber,
        String serialNumber,
        String stockLocation,
        String resourceStatus,
        Map<String, Object> attributes) {}
