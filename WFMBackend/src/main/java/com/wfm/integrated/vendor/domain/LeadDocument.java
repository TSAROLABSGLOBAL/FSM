package com.wfm.integrated.vendor.domain;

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
@Table(name = "leads")
public class LeadDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId = "default";

    private String name;
    private String email;
    private String phone;

    @Column(name = "vendor_id")
    private String vendorId;

    @Column(name = "managed_technicians")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> managedTechnicians = new ArrayList<>();

    @Column(name = "max_managed_technicians")
    private int maxManagedTechnicians = 10;

    @Column(name = "current_managed_count")
    private int currentManagedCount;

    private String status = "active";

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
