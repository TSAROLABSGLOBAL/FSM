package com.wfm.integrated.process.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

/**
 * A device marked faulty on a task. UIM owns the fault lifecycle; this row is the WFM snapshot
 * (identity, fault reason, and notes) shown in the Task Details "Faulty Device(s)" pane.
 */
@Data
@Entity
@Table(name = "task_faulty_devices")
public class TaskFaultyDeviceDocument {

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

    @Column(name = "mac_id")
    private String macId;

    @Column(name = "asset_tag")
    private String assetTag;

    @Column(name = "model_number")
    private String modelNumber;

    private String manufacturer;

    private String category;

    @Column(name = "equipment_type")
    private String equipmentType;

    @Column(name = "resource_status")
    private String resourceStatus;

    @Column(name = "lifecycle_sub_state")
    private String lifecycleSubState;

    @Column(name = "device_type")
    private String deviceType;

    @Column(name = "fault_reason")
    private String faultReason;

    private String notes;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();
}
