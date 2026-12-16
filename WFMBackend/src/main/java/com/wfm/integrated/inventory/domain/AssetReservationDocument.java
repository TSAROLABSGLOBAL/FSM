package com.wfm.integrated.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

@Data
@Entity
@Table(name = "asset_reservations")
public class AssetReservationDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "task_id")
    private String taskId;

    @Column(name = "work_order_id")
    private String workOrderId;

    @Column(name = "external_resource_id")
    private String externalResourceId;

    @Column(name = "resource_type")
    private String resourceType;

    @Column(name = "part_number")
    private String partNumber;

    @Column(name = "serial_number")
    private String serialNumber;

    @Column(name = "collection_location")
    private String collectionLocation;

    private int quantity = 1;

    private String status = "reserved";

    @Column(name = "reservation_number")
    private String reservationNumber;

    private String provider;

    /** Latest custody state: issued | collected | returned | installed | unavailable */
    @Column(name = "custody_status")
    private String custodyStatus;

    /** Serial confirmed at collection / install time (may differ from reserved serial). */
    @Column(name = "confirmed_serial_number")
    private String confirmedSerialNumber;

    /** pending | synced | failed — inventory consume/return outcome */
    @Column(name = "sync_status")
    private String syncStatus;

    @Column(name = "sync_error")
    private String syncError;

    @Column(name = "last_sync_at")
    private Instant lastSyncAt;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
