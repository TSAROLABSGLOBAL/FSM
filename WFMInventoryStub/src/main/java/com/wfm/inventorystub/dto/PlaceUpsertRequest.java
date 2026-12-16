package com.wfm.inventorystub.dto;

/**
 * Body for creating / updating a place. On create, {@code id} may be supplied to use a stable
 * human-readable id (e.g. "PLACE-WH-CENTRAL"); if omitted one is generated. On update (PATCH) any
 * {@code null} field is left unchanged.
 */
public record PlaceUpsertRequest(
        String id,
        String name,
        String placeType,
        Double latitude,
        Double longitude,
        String countryCode,
        String postalCode,
        String addressLine,
        String city,
        String stateProvince,
        String parentPlaceId,
        String status) {
}
