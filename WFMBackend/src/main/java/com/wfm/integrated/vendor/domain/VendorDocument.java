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
@Table(name = "vendors")
public class VendorDocument {

    @Id
    private String id;

    @Column(name = "tenant_id")
    private String tenantId = "default";

    private String name;
    private String description;

    @Column(name = "contact_email")
    private String contactEmail;

    @Column(name = "contact_phone")
    private String contactPhone;

    private String address;
    private String status = "active";

    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> capabilities = new ArrayList<>();

    @Column(name = "service_areas")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> serviceAreas = new ArrayList<>();

    @Column(name = "technician_count")
    private int technicianCount;

    @Column(name = "lead_count")
    private int leadCount;

    @Column(name = "created_at")
    private Instant createdAt = Instant.now();

    @Column(name = "updated_at")
    private Instant updatedAt = Instant.now();
}
