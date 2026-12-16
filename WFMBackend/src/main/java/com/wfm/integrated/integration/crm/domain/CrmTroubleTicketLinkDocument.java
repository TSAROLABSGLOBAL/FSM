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
@Table(name = "crm_trouble_ticket_links")
public class CrmTroubleTicketLinkDocument {

    @Id
    private String id;

    @Column(name = "ticket_id")
    private String ticketId;

    @Column(name = "crm_ticket_id")
    private String crmTicketId;

    @Column(name = "work_order_id")
    private String workOrderId;

    @Column(name = "external_id")
    private String externalId;

    @Column(name = "tmf_status")
    private String tmfStatus = "acknowledged";

    @Column(name = "ticket_type")
    private String ticketType;

    private String severity;

    private String priority;

    private String name;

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

    @Column(name = "last_update")
    private Instant lastUpdate;
}
