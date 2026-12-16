package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/** Response of {@code GET /resource/{id}/faultHistory}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record FaultHistoryDto(
        String resourceId,
        String serialNumber,
        String assetTag,
        String lifecycleState,
        FaultDto currentFault,
        ReplacementDto replacement,
        DispositionDto disposition,
        int eventCount,
        List<FaultEventDto> events) {
}
