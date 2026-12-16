package com.wfm.inventorystub.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * UIM Place (GeographicSite) JSON representation. A place holds the coordinates and country a
 * resource inherits when it is assigned there.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PlaceDto(
        String id,
        @JsonProperty("@type") String type,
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
        String status,
        Long placeVersion,
        String href) {
}
