package com.wfm.integrated.integration.crm.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.Data;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Data
@Entity
@Table(name = "crm_appointment_links")
public class CrmAppointmentLinkDocument {

    @Id
    private String id;

    @Column(name = "appointment_id")
    private String appointmentId;

    @Column(name = "crm_order_id")
    private String crmOrderId;

    @Column(name = "work_order_id")
    private String workOrderId;

    @Column(name = "external_id")
    private String externalId;

    @Column(name = "tmf_status")
    private String tmfStatus = "initialized";

    private String category;

    private String description;

    @Column(name = "related_place")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String, Object> relatedPlace = new HashMap<>();

    @Column(name = "related_party")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<Map<String, Object>> relatedParty = new ArrayList<>();

    @Column(name = "related_entity")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<Map<String, Object>> relatedEntity = new ArrayList<>();

    @Column(name = "created_at")
    private Instant createdAt;
}
