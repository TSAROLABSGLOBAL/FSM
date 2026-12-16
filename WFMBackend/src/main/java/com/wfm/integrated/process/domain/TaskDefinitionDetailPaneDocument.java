package com.wfm.integrated.process.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Data;

/**
 * Maps a task definition (BPMN user-task id) to an optional Task Details pane it shows, e.g.
 * {@code fiber-install -> inventory-device}. Known pane keys: {@code inventory-device} (Inventory
 * Devices), {@code faulty-device} (Faulty Device(s)) and {@code reserve-material} (Reserve
 * Materials).
 */
@Data
@Entity
@Table(name = "task_definition_detail_panes")
public class TaskDefinitionDetailPaneDocument {

    @Id
    private String id;

    @Column(name = "task_definition_id")
    private String taskDefinitionId;

    @Column(name = "pane_key")
    private String paneKey;

    @Column(name = "display_order")
    private int displayOrder;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();
}
