package com.wfm.inventorystub.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.OffsetDateTime;

/**
 * Represents a UIM Place (GeographicSite) — a physical location that inventory resources can be
 * assigned to: Warehouse, Depot, Store, Vehicle (technician van), CustomerSite, DataCenter, ...
 *
 * <p>A {@link ResourceEntity#getPlace()} holds the id of the PlaceEntity it currently sits at, so a
 * device inherits its geographic coordinates and country from its place. This enables the
 * "devices near a task / technician location" search.
 */
@Entity
@Table(name = "uim_place")
public class PlaceEntity {

    /** Place id, e.g. "PLACE-WH-CENTRAL". */
    @Id
    @Column(name = "id", length = 128)
    private String id;

    @Column(name = "name", length = 256)
    private String name;

    /** Warehouse | Depot | Store | Vehicle | CustomerSite | DataCenter | ... */
    @Column(name = "place_type", length = 64)
    private String placeType;

    @Column(name = "latitude")
    private Double latitude;

    @Column(name = "longitude")
    private Double longitude;

    /** ISO 3166-1 alpha-2 country code (e.g. "US", "CA"). */
    @Column(name = "country_code", length = 8)
    private String countryCode;

    @Column(name = "postal_code", length = 32)
    private String postalCode;

    @Column(name = "address_line", length = 256)
    private String addressLine;

    @Column(name = "city", length = 128)
    private String city;

    @Column(name = "state_province", length = 128)
    private String stateProvince;

    /** Parent place id — models the Company > Warehouse > Van hierarchy. */
    @Column(name = "parent_place_id", length = 128)
    private String parentPlaceId;

    /** ACTIVE | INACTIVE. */
    @Column(name = "status", length = 32)
    private String status = "ACTIVE";

    @Version
    @Column(name = "place_version")
    private Long placeVersion;

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    public PlaceEntity() {
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getPlaceType() {
        return placeType;
    }

    public void setPlaceType(String placeType) {
        this.placeType = placeType;
    }

    public Double getLatitude() {
        return latitude;
    }

    public void setLatitude(Double latitude) {
        this.latitude = latitude;
    }

    public Double getLongitude() {
        return longitude;
    }

    public void setLongitude(Double longitude) {
        this.longitude = longitude;
    }

    public String getCountryCode() {
        return countryCode;
    }

    public void setCountryCode(String countryCode) {
        this.countryCode = countryCode;
    }

    public String getPostalCode() {
        return postalCode;
    }

    public void setPostalCode(String postalCode) {
        this.postalCode = postalCode;
    }

    public String getAddressLine() {
        return addressLine;
    }

    public void setAddressLine(String addressLine) {
        this.addressLine = addressLine;
    }

    public String getCity() {
        return city;
    }

    public void setCity(String city) {
        this.city = city;
    }

    public String getStateProvince() {
        return stateProvince;
    }

    public void setStateProvince(String stateProvince) {
        this.stateProvince = stateProvince;
    }

    public String getParentPlaceId() {
        return parentPlaceId;
    }

    public void setParentPlaceId(String parentPlaceId) {
        this.parentPlaceId = parentPlaceId;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public Long getPlaceVersion() {
        return placeVersion;
    }

    public void setPlaceVersion(Long placeVersion) {
        this.placeVersion = placeVersion;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(OffsetDateTime createdAt) {
        this.createdAt = createdAt;
    }

    public OffsetDateTime getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(OffsetDateTime updatedAt) {
        this.updatedAt = updatedAt;
    }
}
