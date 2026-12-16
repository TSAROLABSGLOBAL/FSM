package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;

/**
 * UIM resource JSON representation as returned by the v4 REST API
 * (physicalDevice / equipment / logicalDevice / resource).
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
        FaultDto fault,
        ReplacementDto replacement,
        DispositionDto disposition,
        List<ResourceCharacteristicDto> resourceCharacteristic,
        Long resourceVersion,
        String href) {
}
