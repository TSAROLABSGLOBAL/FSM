package com.wfm.integrated.vision.web.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.Map;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AssignedInventoryDto(
        boolean requiresInventory,
        String reservationNumber,
        List<Map<String, Object>> assignedResources) {}
