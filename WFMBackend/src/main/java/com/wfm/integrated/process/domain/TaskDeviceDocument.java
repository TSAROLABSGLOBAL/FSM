package com.wfm.integrated.process.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * A snapshot of an inventory (UIM) device assigned to a task instance. Multiple rows may exist per
 * task instance; UIM remains the system of record for device state while WFM stores the assignment
 * snapshot with the device's key attributes.
 */
@Data
@Entity
@Table(name = "tasks_devices")
public class TaskDeviceDocument {

    @Id
    private String id;

    @Column(name = "task_instance_id")
    private String taskInstanceId;

    @Column(name = "inventory_device_id")
    private String inventoryDeviceId;

    private String name;

    @Column(name = "part_number")
    private String partNumber;

    @Column(name = "serial_number")
    private String serialNumber;

    private String manufacturer;

    @Column(name = "model_number")
    private String modelNumber;

    private String category;

    @Column(name = "equipment_type")
    private String equipmentType;

    @Column(name = "resource_status")
    private String resourceStatus;

    @Column(name = "device_type")
    private String deviceType;

    /**
     * Current latitude for the assignment. Set from the UIM place at assign time, overwritten with
     * the task site coordinates on install, and restored from {@link #place} on uninstall.
     */
    private Double latitude;

    /**
     * Current longitude for the assignment. Set from the UIM place at assign time, overwritten with
     * the task site coordinates on install, and restored from {@link #place} on uninstall.
     */
    private Double longitude;

    @Column(name = "postal_code")
    private String postalCode;

    @Column(name = "country_code")
    private String countryCode;

    /**
     * Snapshot of the UIM place (GeographicSite) associated with the inventory device at assign
     * time. Retained so uninstall can restore latitude/longitude without re-fetching inventory.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> place;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();
}
