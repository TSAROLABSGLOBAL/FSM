package com.wfm.integrated.integration.inventory.dto;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * A device returned by the Inventory Stub's location-scoped search, enriched with its place and the
 * great-circle distance (km) from the query origin. Mirrors
 * {@code com.wfm.inventorystub.dto.NearbyResourceDto}.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record NearbyResourceDto(
        Double distanceKm,
        PlaceDto place,
        ResourceDto resource) {}
