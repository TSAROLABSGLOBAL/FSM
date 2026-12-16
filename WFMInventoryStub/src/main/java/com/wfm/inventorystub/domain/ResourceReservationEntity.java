package com.wfm.inventorystub.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Represents a UIM resourceReservation. One reservation can cover multiple resources
 * (bulk reservation), which is the field reality for a work-order task.
 */
@Entity
@Table(name = "uim_resource_reservation")
public class ResourceReservationEntity {

    /** Reservation number, e.g. "WFM-default-ORD-001-TASK-42". */
    @Id
    @Column(name = "reservation_number", length = 128)
    private String reservationNumber;

    /** Shortterm | Longterm. */
    @Column(name = "reservation_type", length = 32)
    private String reservationType;

    @Column(name = "start_date", length = 32)
    private String startDate;

    @Column(name = "expiry_date", length = 32)
    private String expiryDate;

    /** Order | Task | ServiceOrder | ... */
    @Column(name = "reserved_for_type", length = 64)
    private String reservedForType;

    @Column(name = "reserved_for", length = 128)
    private String reservedFor;

    @Column(name = "reason", length = 512)
    private String reason;

    /** RESERVED | COMPLETED | CANCELLED. */
    @Column(name = "state", length = 32)
    private String state;

    @ElementCollection(fetch = jakarta.persistence.FetchType.EAGER)
    @CollectionTable(name = "uim_reservation_resource",
            joinColumns = @JoinColumn(name = "reservation_number"))
    @Column(name = "resource_id", length = 128)
    private List<String> resourceIds = new ArrayList<>();

    @Column(name = "created_at")
    private OffsetDateTime createdAt;

    @Column(name = "updated_at")
    private OffsetDateTime updatedAt;

    public ResourceReservationEntity() {
    }

    public String getReservationNumber() {
        return reservationNumber;
    }

    public void setReservationNumber(String reservationNumber) {
        this.reservationNumber = reservationNumber;
    }

    public String getReservationType() {
        return reservationType;
    }

    public void setReservationType(String reservationType) {
        this.reservationType = reservationType;
    }

    public String getStartDate() {
        return startDate;
    }

    public void setStartDate(String startDate) {
        this.startDate = startDate;
    }

    public String getExpiryDate() {
        return expiryDate;
    }

    public void setExpiryDate(String expiryDate) {
        this.expiryDate = expiryDate;
    }

    public String getReservedForType() {
        return reservedForType;
    }

    public void setReservedForType(String reservedForType) {
        this.reservedForType = reservedForType;
    }

    public String getReservedFor() {
        return reservedFor;
    }

    public void setReservedFor(String reservedFor) {
        this.reservedFor = reservedFor;
    }

    public String getReason() {
        return reason;
    }

    public void setReason(String reason) {
        this.reason = reason;
    }

    public String getState() {
        return state;
    }

    public void setState(String state) {
        this.state = state;
    }

    public List<String> getResourceIds() {
        return resourceIds;
    }

    public void setResourceIds(List<String> resourceIds) {
        this.resourceIds = resourceIds;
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
