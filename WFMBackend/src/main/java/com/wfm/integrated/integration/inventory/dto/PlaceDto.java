package com.wfm.integrated.integration.inventory.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * UIM Place (GeographicSite) returned by the Inventory Stub. Mirrors
 * {@code com.wfm.inventorystub.dto.PlaceDto}.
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
        String href) {}
