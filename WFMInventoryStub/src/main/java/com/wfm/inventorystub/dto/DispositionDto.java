package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.OffsetDateTime;

/** Recorded disposition of a recovered device, nested on {@link ResourceDto} as {@code disposition}. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DispositionDto(
        String action,
        String status,
        String rmaNumber,
        String vendor,
        String carrier,
        String trackingNumber,
        String location,
        String notes,
        String recordedBy,
        OffsetDateTime recordedAt,
        String disposition) {
}
