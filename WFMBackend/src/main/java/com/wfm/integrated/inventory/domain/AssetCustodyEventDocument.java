package com.wfm.integrated.inventory.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Data
@Entity
@Table(name = "asset_custody_events")
public class AssetCustodyEventDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId;

    @Column(name = "reservation_id")
    private String reservationId;

    @Column(name = "task_id")
    private String taskId;

    @Column(name = "work_order_id")
    private String workOrderId;

    @Column(name = "event_type")
    private String eventType;

    @Column(name = "serial_number")
    private String serialNumber;

    private String location;

    private String notes;

    private String actor;

    @Column(name = "alternate_resource_ids")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> alternateResourceIds = new ArrayList<>();

    @Column(name = "reschedule_suggested")
    private boolean rescheduleSuggested;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();
}
