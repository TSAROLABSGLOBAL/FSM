package com.wfm.integrated.process.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

/**
 * A material reserved for a task in the Material Inventory. The inventory stub owns quantities;
 * this row is the WFM snapshot shown in the Task Details "Reserve Materials" pane. The task id is
 * the inventory reservation number.
 */
@Data
@Entity
@Table(name = "task_materials")
public class TaskMaterialDocument {

    @Id
    private String id;

    @Column(name = "task_instance_id")
    private String taskInstanceId;

    @Column(name = "reservation_number")
    private String reservationNumber;

    @Column(name = "material_id")
    private String materialId;

    @Column(name = "material_name")
    private String materialName;

    @Column(name = "pack_size")
    private String packSize;

    private String manufacturer;

    private String specifications;

    @Column(name = "reserved_quantity")
    private int reservedQuantity;

    @Column(name = "confirmed_quantity")
    private int confirmedQuantity;

    @Column(name = "available_quantity")
    private Integer availableQuantity;

    /** RESERVED, CONFIRMED or PARTIALLY_CONFIRMED. */
    private String status;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
