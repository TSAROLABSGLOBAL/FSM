package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A resource returned by the "devices near a location" search, enriched with the place it sits at
 * and its great-circle distance (km) from the query origin.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record NearbyResourceDto(
        Double distanceKm,
        PlaceDto place,
        ResourceDto resource) {
}
