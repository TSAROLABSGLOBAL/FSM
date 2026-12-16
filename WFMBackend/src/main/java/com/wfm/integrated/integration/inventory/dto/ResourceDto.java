package com.wfm.integrated.integration.inventory.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * UIM resource representation returned by the Inventory Stub for physicalDevice / equipment /
 * logicalDevice / resource endpoints. Mirrors {@code com.wfm.inventorystub.dto.ResourceDto}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ResourceDto(
        String id,
        @JsonProperty("@type") String type,
        String name,
        String partNumber,
        String serialNumber,
        String manufacturer,
        String modelNumber,
        String operator,
        String category,
        String equipmentType,
        String ipAddress,
        String macId,
        String assetTag,
        String resourceStatus,
        String lifecycleState,
        String lifecycleSubState,
        String networkLocation,
        String customerId,
        String serviceId,
        String place,
        String reservationNumber,
        List<ResourceCharacteristicDto> resourceCharacteristic,
        Long resourceVersion,
        String href,
        java.util.Map<String, Object> fault,
        java.util.Map<String, Object> replacement,
        java.util.Map<String, Object> disposition) {}
