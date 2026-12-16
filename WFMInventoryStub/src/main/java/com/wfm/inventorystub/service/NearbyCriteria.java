package com.wfm.inventorystub.service;

/** Filters for the location-scoped "devices near a point" search. */
public record NearbyCriteria(
        Double lat,
        Double lon,
        Double radiusKm,
        String type,
        String resourceStatus,
        String countryCode,
        int limit) {
}
